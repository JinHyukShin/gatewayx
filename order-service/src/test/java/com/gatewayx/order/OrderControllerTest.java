package com.gatewayx.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.order.dto.OrderRequest;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * OrderController 통합 테스트 (Testcontainers + MockMvc)
 *
 * 테스트 시나리오:
 * Happy Path:
 *   - POST /api/v1/orders -- 정상 주문 생성 (201)
 *   - GET  /api/v1/orders -- 빈 목록 반환 (200)
 *   - GET  /api/v1/orders -- 데이터 있을 때 목록 반환
 *   - GET  /api/v1/orders/{id} -- 존재하는 주문 조회 (200)
 *
 * Sad Path (의심병 환자의 시선):
 *   - 필수 필드 누락 → 400
 *   - 존재하지 않는 ID 조회 → 404
 *   - 음수 ID 조회 → 처리 확인
 *   - 가격 0원 → 처리 확인 (@Positive 위반 → 400)
 *   - 수량 0 → 처리 확인 (@Positive 위반 → 400)
 *   - productName 빈 문자열 → 400
 *   - 잘못된 JSON body → 400
 *   - MAX_VALUE ID 조회 → 404
 *
 * 의심 포인트:
 *   - NULL이 들어오면? → 400 처리 검증
 *   - 동시 요청? → 각 테스트는 @Transactional로 격리
 *   - DB 연결이 실패하면? → Testcontainers가 실제 PG 컨테이너 보장
 */
@DisplayName("OrderController 통합 테스트")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
@Transactional
class OrderControllerTest {

    private static final String BASE_URL = "/api/v1/orders";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("gatewayx_order_test")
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
    // Happy Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("POST /api/v1/orders — 주문 생성")
    class CreateOrderTest {

        @Test
        @DisplayName("정상 요청으로 주문 생성 시 201 반환, 응답에 id 포함")
        void createOrder_validRequest_returns201WithId() throws Exception {
            OrderRequest request = new OrderRequest("노트북", 2, new BigDecimal("1500000.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.id").exists())
                    .andExpect(jsonPath("$.data.productName").value("노트북"))
                    .andExpect(jsonPath("$.data.quantity").value(2))
                    .andExpect(jsonPath("$.data.status").value("PENDING"));
        }

        @Test
        @DisplayName("수량 1(최솟값)으로 주문 생성 성공")
        void createOrder_quantityOne_returns201() throws Exception {
            OrderRequest request = new OrderRequest("볼펜", 1, new BigDecimal("500.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.quantity").value(1));
        }

        @Test
        @DisplayName("소수점 가격으로 주문 생성 성공 (정밀도 보존)")
        void createOrder_decimalPrice_precisionPreserved() throws Exception {
            OrderRequest request = new OrderRequest("케이블", 3, new BigDecimal("9.99"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.price").value(9.99));
        }

        @Test
        @DisplayName("응답에 createdAt 타임스탬프가 포함되어야 한다")
        void createOrder_responseContainsCreatedAt() throws Exception {
            OrderRequest request = new OrderRequest("모니터", 1, new BigDecimal("300000.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.createdAt").exists());
        }
    }

    @Nested
    @DisplayName("GET /api/v1/orders — 주문 목록 조회")
    class GetOrdersTest {

        @Test
        @DisplayName("데이터 없을 때 빈 배열 반환 (200) — null 대신 빈 배열이어야 한다")
        void getOrders_noData_returnsEmptyList() throws Exception {
            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data").isEmpty());
        }

        @Test
        @DisplayName("데이터 있을 때 목록 반환 — 생성한 수만큼 항목 존재")
        void getOrders_withData_returnsAllOrders() throws Exception {
            // given: 주문 3개 생성
            createTestOrder("상품A", 1, "1000.00");
            createTestOrder("상품B", 2, "2000.00");
            createTestOrder("상품C", 3, "3000.00");

            // when & then
            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(3)))
                    .andExpect(jsonPath("$.data[*].productName",
                            containsInAnyOrder("상품A", "상품B", "상품C")));
        }

        @Test
        @DisplayName("목록 응답에 error 필드가 없어야 한다 (success=true)")
        void getOrders_successResponse_noErrorField() throws Exception {
            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.error").doesNotExist());
        }
    }

    @Nested
    @DisplayName("GET /api/v1/orders/{id} — 주문 단건 조회")
    class GetOrderByIdTest {

        @Test
        @DisplayName("존재하는 주문 ID로 조회 시 200 반환, 주문 상세 일치")
        void getOrderById_existingId_returns200() throws Exception {
            // given: 주문 생성 후 id 추출
            String response = mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new OrderRequest("마우스", 1, new BigDecimal("50000.00")))))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();

            Long id = objectMapper.readTree(response).path("data").path("id").asLong();

            // when & then
            mockMvc.perform(get(BASE_URL + "/" + id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(id))
                    .andExpect(jsonPath("$.data.productName").value("마우스"));
        }

        // ------------------------------------------------------------------
        // Sad Path
        // ------------------------------------------------------------------

        @Test
        @DisplayName("존재하지 않는 ID(9999999) 조회 시 404 반환, error.code=NOT_FOUND")
        void getOrderById_nonExistentId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/9999999"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        }

        @Test
        @DisplayName("음수 ID(-1) 조회 시 404 반환 (DB에 음수 id 없음)")
        void getOrderById_negativeId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/-1"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Long.MAX_VALUE ID 조회 시 404 반환")
        void getOrderById_maxLongId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/" + Long.MAX_VALUE))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("0 ID 조회 시 404 반환")
        void getOrderById_zeroId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/0"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("숫자 아닌 ID(abc) 조회 시 4xx 반환 (타입 변환 실패)")
        void getOrderById_nonNumericId_returns4xx() throws Exception {
            mockMvc.perform(get(BASE_URL + "/abc"))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("404 응답에 data 필드가 없어야 한다 (success=false)")
        void getOrderById_notFound_noDataField() throws Exception {
            mockMvc.perform(get(BASE_URL + "/999"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
    }

    // -------------------------------------------------------------------------
    // Sad Path — 요청 유효성 검사
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("POST /api/v1/orders — 유효성 검사 실패 (Sad Path)")
    class CreateOrderValidationTest {

        @Test
        @DisplayName("productName 누락(null) 시 400 반환")
        void createOrder_missingProductName_returns400() throws Exception {
            String body = """
                    {"quantity": 1, "price": 1000.00}
                    """;

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("productName 빈 문자열 시 400 반환 (@NotBlank 위반)")
        void createOrder_emptyProductName_returns400() throws Exception {
            OrderRequest request = new OrderRequest("", 1, new BigDecimal("1000.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("productName 공백만 있는 경우 400 반환 (@NotBlank 위반)")
        void createOrder_blankProductName_returns400() throws Exception {
            OrderRequest request = new OrderRequest("   ", 1, new BigDecimal("1000.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("quantity 누락(null) 시 400 반환 (@NotNull 위반)")
        void createOrder_missingQuantity_returns400() throws Exception {
            String body = """
                    {"productName": "상품", "price": 1000.00}
                    """;

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("quantity가 0일 때 400 반환 (@Positive 위반 — 0은 양수가 아님)")
        void createOrder_zeroQuantity_returns400() throws Exception {
            OrderRequest request = new OrderRequest("상품", 0, new BigDecimal("1000.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("quantity가 음수(-5)일 때 400 반환 (@Positive 위반)")
        void createOrder_negativeQuantity_returns400() throws Exception {
            OrderRequest request = new OrderRequest("상품", -5, new BigDecimal("1000.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("quantity가 Integer.MIN_VALUE일 때 400 반환 (경계값)")
        void createOrder_minValueQuantity_returns400() throws Exception {
            OrderRequest request = new OrderRequest("상품", Integer.MIN_VALUE, new BigDecimal("1000.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("price 누락(null) 시 400 반환 (@NotNull 위반)")
        void createOrder_missingPrice_returns400() throws Exception {
            String body = """
                    {"productName": "상품", "quantity": 1}
                    """;

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("price가 음수(-1.00)일 때 400 반환 (@Positive 위반)")
        void createOrder_negativePrice_returns400() throws Exception {
            OrderRequest request = new OrderRequest("상품", 1, new BigDecimal("-1.00"));

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("price가 0일 때 400 반환 (@Positive 위반 — 0은 양수가 아님)")
        void createOrder_zeroPrice_returns400() throws Exception {
            OrderRequest request = new OrderRequest("상품", 1, BigDecimal.ZERO);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("body 자체가 빈 JSON {} 시 400 반환 (필수 필드 전부 누락)")
        void createOrder_emptyJsonBody_returns400() throws Exception {
            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Content-Type 없이 body 전송 시 415 또는 400 반환")
        void createOrder_noContentType_returns4xx() throws Exception {
            mockMvc.perform(post(BASE_URL)
                            .content("{\"productName\":\"X\",\"quantity\":1,\"price\":100}"))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("완전히 잘못된 JSON 문자열 전송 시 400 반환")
        void createOrder_malformedJson_returns400() throws Exception {
            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("this is not json at all"))
                    .andExpect(status().isBadRequest());
        }
    }

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    private void createTestOrder(String productName, int quantity, String price) throws Exception {
        mockMvc.perform(post(BASE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new OrderRequest(productName, quantity, new BigDecimal(price)))));
    }
}
