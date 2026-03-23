package com.gatewayx.admin.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * RouteController 통합 테스트 (Testcontainers + MockMvc, QA 관점: Sad Path 우선)
 *
 * Sprint 4: 동적 라우팅 CRUD API 검증
 *
 * 의심 포인트:
 * - routeId 중복 시 UniqueConstraint 위반이 409로 매핑되는가, 아니면 500으로 새나가는가?
 * - 비활성(enabled=false) 라우트가 GET 목록에 포함되는가?
 * - DELETE 후 GET 시 실제로 404인가, 아니면 soft delete 여부?
 * - reload API 호출 시 200인지 확인 — 내부 RefreshRoutesEvent 발행 포함.
 * - predicates/filters가 없는 라우트 생성 시 정상 처리되는가?
 * - routeId=null 또는 uri=null 전송 시 400인가?
 */
@DisplayName("RouteController 통합 테스트")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@Transactional
class RouteControllerTest {

    private static final String BASE_URL = "/api/v1/admin/routes";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("gatewayx_admin_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.jpa.properties.hibernate.dialect",
                () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("eureka.client.register-with-eureka", () -> "false");
        registry.add("eureka.client.fetch-registry", () -> "false");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    // -------------------------------------------------------------------------
    // POST /api/v1/admin/routes — 라우트 생성
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("POST /api/v1/admin/routes — 라우트 생성")
    class CreateRouteTest {

        @Test
        @DisplayName("유효한 요청으로 라우트 생성 시 201 반환, id 포함 응답")
        void createRoute_validRequest_returns201WithId() throws Exception {
            String body = buildRouteRequest("user-service-route", "lb://USER-SERVICE", 1, true,
                    List.of(Map.of("name", "Path", "args", Map.of("pattern", "/api/v1/users/**"))),
                    List.of(Map.of("name", "StripPrefix", "args", Map.of("parts", "0"))));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.id").exists())
                    .andExpect(jsonPath("$.data.routeId").value("user-service-route"))
                    .andExpect(jsonPath("$.data.uri").value("lb://USER-SERVICE"))
                    .andExpect(jsonPath("$.data.enabled").value(true));
        }

        @Test
        @DisplayName("predicates와 filters가 응답 데이터에 포함된다")
        void createRoute_withPredicatesAndFilters_includedInResponse() throws Exception {
            String body = buildRouteRequest("order-route", "lb://ORDER-SERVICE", 2, true,
                    List.of(Map.of("name", "Path", "args", Map.of("pattern", "/api/v1/orders/**")),
                            Map.of("name", "Method", "args", Map.of("methods", "GET,POST"))),
                    List.of(Map.of("name", "AddRequestHeader", "args",
                            Map.of("name", "X-Gateway", "value", "GatewayX"))));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.predicates").isArray())
                    .andExpect(jsonPath("$.data.predicates", hasSize(2)))
                    .andExpect(jsonPath("$.data.filters").isArray())
                    .andExpect(jsonPath("$.data.filters", hasSize(1)));
        }

        @Test
        @DisplayName("predicates 없이 라우트 생성 시 201 반환 — 빈 배열 허용")
        void createRoute_withoutPredicates_returns201() throws Exception {
            String body = buildRouteRequest("minimal-route", "http://localhost:9090", 0, true,
                    List.of(), List.of());

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.predicates").isArray())
                    .andExpect(jsonPath("$.data.filters").isArray());
        }

        // ------------------------------------------------------------------
        // Sad Path — 필수 필드 누락
        // ------------------------------------------------------------------

        @Test
        @DisplayName("routeId 누락(null) 시 400 반환")
        void createRoute_missingRouteId_returns400() throws Exception {
            String body = """
                    {
                      "uri": "lb://USER-SERVICE",
                      "order": 1,
                      "enabled": true,
                      "predicates": [],
                      "filters": []
                    }
                    """;

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("uri 누락(null) 시 400 반환")
        void createRoute_missingUri_returns400() throws Exception {
            String body = """
                    {
                      "routeId": "no-uri-route",
                      "order": 1,
                      "enabled": true,
                      "predicates": [],
                      "filters": []
                    }
                    """;

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("routeId 빈 문자열 시 400 반환 (@NotBlank 위반)")
        void createRoute_emptyRouteId_returns400() throws Exception {
            String body = buildRouteRequest("", "lb://USER-SERVICE", 1, true,
                    List.of(), List.of());

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("빈 JSON {} 전송 시 400 반환 — 필수 필드 전부 누락")
        void createRoute_emptyJson_returns400() throws Exception {
            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }

        // ------------------------------------------------------------------
        // Sad Path — 중복 routeId
        // ------------------------------------------------------------------

        @Test
        @DisplayName("동일 routeId로 두 번 생성 시 두 번째 요청에서 409 반환")
        void createRoute_duplicateRouteId_returns409() throws Exception {
            String body = buildRouteRequest("duplicate-route", "lb://USER-SERVICE", 1, true,
                    List.of(), List.of());

            // 첫 번째 생성 — 성공
            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated());

            // 두 번째 생성 — 중복 → 409
            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false));
        }
    }

    // -------------------------------------------------------------------------
    // GET /api/v1/admin/routes — 전체 목록 조회
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("GET /api/v1/admin/routes — 전체 목록 조회")
    class GetRoutesTest {

        @Test
        @DisplayName("데이터 없을 때 빈 배열 반환 (200) — null 대신 빈 배열")
        void getRoutes_noData_returnsEmptyList() throws Exception {
            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data").isEmpty());
        }

        @Test
        @DisplayName("활성 라우트 3개 생성 후 목록 조회 시 3개 반환")
        void getRoutes_withActiveRoutes_returnsAll() throws Exception {
            createRoute("route-1", "lb://SVC-1");
            createRoute("route-2", "lb://SVC-2");
            createRoute("route-3", "lb://SVC-3");

            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(3)))
                    .andExpect(jsonPath("$.data[*].routeId",
                            containsInAnyOrder("route-1", "route-2", "route-3")));
        }

        @Test
        @DisplayName("비활성(enabled=false) 라우트는 목록에서 제외된다")
        void getRoutes_inactiveRoute_excludedFromList() throws Exception {
            // 활성 라우트 1개, 비활성 라우트 1개 생성
            createRoute("active-route", "lb://ACTIVE-SVC");
            createInactiveRoute("inactive-route", "lb://INACTIVE-SVC");

            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    // 비활성 라우트는 제외 → 1개만 반환
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].routeId").value("active-route"));
        }

        @Test
        @DisplayName("목록 응답 항목에 routeId, uri, enabled 필드가 포함된다")
        void getRoutes_responseContainsRequiredFields() throws Exception {
            createRoute("field-check-route", "lb://FIELD-SVC");

            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].routeId").exists())
                    .andExpect(jsonPath("$.data[0].uri").exists())
                    .andExpect(jsonPath("$.data[0].enabled").exists());
        }
    }

    // -------------------------------------------------------------------------
    // GET /api/v1/admin/routes/{id} — 상세 조회
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("GET /api/v1/admin/routes/{id} — 상세 조회")
    class GetRouteByIdTest {

        @Test
        @DisplayName("존재하는 ID 조회 시 200, predicates와 filters 포함")
        void getRouteById_existingId_returns200WithPredicatesAndFilters() throws Exception {
            // given: predicates, filters 포함 생성
            String createBody = buildRouteRequest("detail-route", "lb://DETAIL-SVC", 1, true,
                    List.of(Map.of("name", "Path", "args", Map.of("pattern", "/api/v1/detail/**"))),
                    List.of(Map.of("name", "StripPrefix", "args", Map.of("parts", "0"))));

            String response = mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();

            Long id = objectMapper.readTree(response).path("data").path("id").asLong();

            // when & then
            mockMvc.perform(get(BASE_URL + "/" + id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(id))
                    .andExpect(jsonPath("$.data.routeId").value("detail-route"))
                    .andExpect(jsonPath("$.data.predicates").isArray())
                    .andExpect(jsonPath("$.data.predicates", hasSize(1)))
                    .andExpect(jsonPath("$.data.predicates[0].name").value("Path"))
                    .andExpect(jsonPath("$.data.filters").isArray())
                    .andExpect(jsonPath("$.data.filters", hasSize(1)))
                    .andExpect(jsonPath("$.data.filters[0].name").value("StripPrefix"));
        }

        @Test
        @DisplayName("존재하지 않는 ID(9999999) 조회 시 404 반환")
        void getRouteById_nonExistentId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/9999999"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("음수 ID(-1) 조회 시 404 반환")
        void getRouteById_negativeId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/-1"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Long.MAX_VALUE ID 조회 시 404 반환")
        void getRouteById_maxLongId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/" + Long.MAX_VALUE))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("숫자 아닌 ID(abc) 조회 시 4xx 반환")
        void getRouteById_nonNumericId_returns4xx() throws Exception {
            mockMvc.perform(get(BASE_URL + "/abc"))
                    .andExpect(status().is4xxClientError());
        }
    }

    // -------------------------------------------------------------------------
    // PUT /api/v1/admin/routes/{id} — 수정
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("PUT /api/v1/admin/routes/{id} — 라우트 수정")
    class UpdateRouteTest {

        @Test
        @DisplayName("존재하는 라우트 수정 시 200, 변경된 uri 반환")
        void updateRoute_existingId_returns200WithUpdatedUri() throws Exception {
            // given
            Long id = createRouteAndGetId("update-route", "lb://OLD-SVC");

            String updateBody = buildRouteRequest("update-route", "lb://NEW-SVC", 1, true,
                    List.of(), List.of());

            // when & then
            mockMvc.perform(put(BASE_URL + "/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.uri").value("lb://NEW-SVC"));
        }

        @Test
        @DisplayName("enabled을 false로 변경하면 비활성화된다")
        void updateRoute_disableRoute_returnsEnabledFalse() throws Exception {
            // given
            Long id = createRouteAndGetId("disable-test-route", "lb://SVC");

            String updateBody = buildRouteRequest("disable-test-route", "lb://SVC", 1, false,
                    List.of(), List.of());

            // when & then
            mockMvc.perform(put(BASE_URL + "/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.enabled").value(false));
        }

        @Test
        @DisplayName("predicates 교체 시 새 predicates로 완전히 대체된다")
        void updateRoute_replacePredicates_updatedInResponse() throws Exception {
            // given
            String createBody = buildRouteRequest("pred-update-route", "lb://SVC", 1, true,
                    List.of(Map.of("name", "Path", "args", Map.of("pattern", "/old/**"))),
                    List.of());
            String createResp = mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andReturn().getResponse().getContentAsString();
            Long id = objectMapper.readTree(createResp).path("data").path("id").asLong();

            String updateBody = buildRouteRequest("pred-update-route", "lb://SVC", 1, true,
                    List.of(Map.of("name", "Path", "args", Map.of("pattern", "/new/**")),
                            Map.of("name", "Method", "args", Map.of("methods", "GET"))),
                    List.of());

            // when & then
            mockMvc.perform(put(BASE_URL + "/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.predicates", hasSize(2)));
        }

        @Test
        @DisplayName("존재하지 않는 ID 수정 시 404 반환")
        void updateRoute_nonExistentId_returns404() throws Exception {
            String body = buildRouteRequest("ghost-route", "lb://GHOST-SVC", 1, true,
                    List.of(), List.of());

            mockMvc.perform(put(BASE_URL + "/9999999")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isNotFound());
        }
    }

    // -------------------------------------------------------------------------
    // DELETE /api/v1/admin/routes/{id} — 삭제
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("DELETE /api/v1/admin/routes/{id} — 라우트 삭제")
    class DeleteRouteTest {

        @Test
        @DisplayName("존재하는 라우트 삭제 시 204 또는 200 반환")
        void deleteRoute_existingId_returns2xx() throws Exception {
            Long id = createRouteAndGetId("delete-me-route", "lb://DELETE-SVC");

            mockMvc.perform(delete(BASE_URL + "/" + id))
                    .andExpect(status().is2xxSuccessful());
        }

        @Test
        @DisplayName("삭제 후 해당 ID 조회 시 404 반환 — 실제로 삭제됨을 확인")
        void deleteRoute_afterDelete_getReturns404() throws Exception {
            Long id = createRouteAndGetId("delete-then-get-route", "lb://SVC");

            mockMvc.perform(delete(BASE_URL + "/" + id))
                    .andExpect(status().is2xxSuccessful());

            // 삭제 후 조회 — 404 확인
            mockMvc.perform(get(BASE_URL + "/" + id))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("존재하지 않는 ID 삭제 시 404 반환")
        void deleteRoute_nonExistentId_returns404() throws Exception {
            mockMvc.perform(delete(BASE_URL + "/9999999"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("삭제된 라우트는 전체 목록에서도 제외된다")
        void deleteRoute_deletedRouteNotInList() throws Exception {
            Long id = createRouteAndGetId("list-delete-route", "lb://LIST-SVC");

            mockMvc.perform(delete(BASE_URL + "/" + id))
                    .andExpect(status().is2xxSuccessful());

            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", not(hasItem(id.intValue()))));
        }
    }

    // -------------------------------------------------------------------------
    // POST /api/v1/admin/routes/reload — 리로드
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("POST /api/v1/admin/routes/reload — 즉시 리로드")
    class ReloadRoutesTest {

        @Test
        @DisplayName("reload 요청 시 200 반환")
        void reloadRoutes_returns200() throws Exception {
            mockMvc.perform(post(BASE_URL + "/reload"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("라우트 생성 후 reload 호출 시 200 반환 — 정상 동작 확인")
        void reloadRoutes_afterCreateRoute_returns200() throws Exception {
            createRoute("reload-test-route", "lb://RELOAD-SVC");

            mockMvc.perform(post(BASE_URL + "/reload"))
                    .andExpect(status().isOk());
        }
    }

    // -------------------------------------------------------------------------
    // 비활성 라우트 제외 확인 (통합 시나리오)
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("비활성 라우트 제외 시나리오")
    class InactiveRouteExclusionTest {

        @Test
        @DisplayName("enabled=false로 생성한 라우트는 목록 조회에서 제외된다")
        void getRoutes_createdAsInactive_notInList() throws Exception {
            createInactiveRoute("created-inactive", "lb://INACTIVE-SVC");

            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].routeId",
                            not(hasItem("created-inactive"))));
        }

        @Test
        @DisplayName("수정으로 비활성화한 라우트는 이후 목록에서 제외된다")
        void getRoutes_disabledViaUpdate_notInList() throws Exception {
            Long id = createRouteAndGetId("to-be-disabled", "lb://SVC");

            // enabled=false로 수정
            String updateBody = buildRouteRequest("to-be-disabled", "lb://SVC", 1, false,
                    List.of(), List.of());
            mockMvc.perform(put(BASE_URL + "/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(updateBody));

            // 목록 확인
            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].routeId",
                            not(hasItem("to-be-disabled"))));
        }

        @Test
        @DisplayName("활성 5개, 비활성 3개 — 목록에 활성 5개만 반환")
        void getRoutes_mixedActiveInactive_returnsOnlyActive() throws Exception {
            for (int i = 1; i <= 5; i++) {
                createRoute("active-route-" + i, "lb://SVC-" + i);
            }
            for (int i = 1; i <= 3; i++) {
                createInactiveRoute("inactive-route-" + i, "lb://INACTIVE-SVC-" + i);
            }

            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(5)));
        }
    }

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    private String buildRouteRequest(String routeId, String uri, int order, boolean enabled,
                                     List<Map<String, Object>> predicates,
                                     List<Map<String, Object>> filters) throws Exception {
        Map<String, Object> req = Map.of(
                "routeId", routeId,
                "uri", uri,
                "order", order,
                "enabled", enabled,
                "predicates", predicates,
                "filters", filters
        );
        return objectMapper.writeValueAsString(req);
    }

    private void createRoute(String routeId, String uri) throws Exception {
        mockMvc.perform(post(BASE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildRouteRequest(routeId, uri, 0, true, List.of(), List.of())));
    }

    private void createInactiveRoute(String routeId, String uri) throws Exception {
        mockMvc.perform(post(BASE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildRouteRequest(routeId, uri, 0, false, List.of(), List.of())));
    }

    private Long createRouteAndGetId(String routeId, String uri) throws Exception {
        String resp = mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(buildRouteRequest(routeId, uri, 0, true, List.of(), List.of())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).path("data").path("id").asLong();
    }
}
