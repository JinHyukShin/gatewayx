package com.gatewayx.user.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.user.dto.ApiKeyRequest;
import com.gatewayx.user.dto.LoginRequest;
import com.gatewayx.user.dto.SignupRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ApiKeyController 통합 테스트 (QA 관점: Sad path 우선)
 *
 * 구현 참고:
 * - ApiKeyController는 X-User-Id 헤더로 사용자를 식별한다 (JWT 토큰이 아님).
 * - revoke, delete 시 userId 소유권 검증이 적용되어 있다.
 * - API Key 원본(rawKey)은 생성 시 응답에 포함되지만 목록 조회에는 null.
 * - rateLimitTier는 FREE|STANDARD|PREMIUM 검증이 적용되어 있다.
 */
@DisplayName("ApiKeyController 통합 테스트")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
@Transactional
class ApiKeyControllerTest {

    private static final String API_KEYS_BASE = "/api/v1/api-keys";
    private static final String AUTH_BASE     = "/api/v1/auth";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("gatewayx_apikey_test")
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
        registry.add("jwt.secret",
                () -> "test-secret-key-that-is-at-least-256-bits-long-for-hmac-sha256-xxxxx");
        registry.add("jwt.access-token-expiry-ms", () -> "1800000");
        registry.add("jwt.refresh-token-expiry-ms", () -> "604800000");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    // 사용자 A의 DB ID
    private Long userAId;

    @BeforeEach
    void setUpUserA() throws Exception {
        // 사용자 A 가입 → userId 1L (첫 번째 사용자)
        SignupRequest signup = new SignupRequest("usera@example.com", "password123!", "사용자A");
        mockMvc.perform(post(AUTH_BASE + "/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(signup)));
        userAId = 1L; // create-drop 환경에서 auto increment 시작값
    }

    // =========================================================================
    // POST /api/v1/api-keys — 생성
    // =========================================================================

    @Nested
    @DisplayName("POST /api/v1/api-keys — API Key 생성")
    class CreateApiKeyTest {

        @Test
        @DisplayName("정상 요청으로 API Key 생성 시 201과 함께 원본 apiKey를 반환한다")
        void createApiKey_validRequest_returns201WithRawApiKey() throws Exception {
            // given
            ApiKeyRequest request = new ApiKeyRequest("prod-key", "프로덕션용", "STANDARD");

            // when & then
            mockMvc.perform(post(API_KEYS_BASE)
                            .header("X-User-Id", userAId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.id").value(notNullValue()))
                    .andExpect(jsonPath("$.data.apiKey").value(notNullValue()))
                    .andExpect(jsonPath("$.data.name").value("prod-key"));
        }

        @Test
        @DisplayName("생성된 apiKey는 'gx_' 접두사로 시작해야 한다 — 키 형식 확인")
        void createApiKey_rawKeyStartsWithGxPrefix() throws Exception {
            // given
            ApiKeyRequest request = new ApiKeyRequest("test-key", null, "STANDARD");

            // when & then
            mockMvc.perform(post(API_KEYS_BASE)
                            .header("X-User-Id", userAId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.apiKey").value(org.hamcrest.Matchers.startsWith("gx_")));
        }

        @Test
        @DisplayName("목록 조회 시 apiKey(원본)가 null이어야 한다 — 원본은 생성 시 1회만 노출")
        void createApiKey_rawKeyNullInListResponse() throws Exception {
            // given: API Key 생성
            ApiKeyRequest request = new ApiKeyRequest("secret-key", null, "STANDARD");
            mockMvc.perform(post(API_KEYS_BASE)
                    .header("X-User-Id", userAId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            // when: 목록 조회
            // then: apiKey 필드가 null (JSON에 포함되지 않음 = @JsonInclude(NON_NULL))
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].apiKey").doesNotExist());
        }

        @Test
        @DisplayName("X-User-Id 헤더 없이 생성 시 400을 반환한다 — 헤더 필수")
        void createApiKey_withoutXUserIdHeader_returns4xx() throws Exception {
            ApiKeyRequest request = new ApiKeyRequest("key", null, "STANDARD");

            mockMvc.perform(post(API_KEYS_BASE)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("name이 null이면 생성 시 400을 반환한다 — @NotBlank 검증")
        void createApiKey_nullName_returns400() throws Exception {
            ApiKeyRequest request = new ApiKeyRequest(null, null, "STANDARD");

            mockMvc.perform(post(API_KEYS_BASE)
                            .header("X-User-Id", userAId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }
    }

    // =========================================================================
    // GET /api/v1/api-keys — 목록 조회
    // =========================================================================

    @Nested
    @DisplayName("GET /api/v1/api-keys — API Key 목록 조회")
    class ListApiKeyTest {

        @Test
        @DisplayName("API Key가 없을 때 빈 배열을 반환한다 — null 배열 금지")
        void listApiKeys_noKeys_returnsEmptyArray() throws Exception {
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data").isEmpty());
        }

        @Test
        @DisplayName("생성한 API Key가 목록에 포함된다")
        void listApiKeys_withKeys_includesCreatedKey() throws Exception {
            // given: API Key 생성
            createApiKeyForUser(userAId, "my-key", "STANDARD");

            // when & then
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data[0].name").value("my-key"));
        }

        @Test
        @DisplayName("X-User-Id 헤더 없이 목록 조회 시 400을 반환한다")
        void listApiKeys_withoutXUserIdHeader_returns4xx() throws Exception {
            mockMvc.perform(get(API_KEYS_BASE))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("[보안 취약점] 사용자 B가 userId를 1로 설정하면 사용자 A의 키 목록을 볼 수 있다")
        void listApiKeys_userBCanSeeUserAKeys_byManipulatingHeader_securityIssue() throws Exception {
            // given: A의 API Key 생성
            createApiKeyForUser(userAId, "a-key", "STANDARD");

            // given: B 가입
            SignupRequest bSignup = new SignupRequest("userb@example.com", "pw!", "B");
            mockMvc.perform(post(AUTH_BASE + "/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(bSignup)));

            // when: B가 X-User-Id를 A의 userId(1)로 설정하여 요청
            // then: A의 키가 반환됨 (보안 취약점 — Gateway 레벨에서 헤더 신뢰)
            // QA NOTE: Gateway 외부에서 X-User-Id 헤더 조작 가능하므로 Nginx/Gateway 레벨 방어 필수
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].name").value("a-key"));
        }
    }

    // =========================================================================
    // PUT /api/v1/api-keys/{id}/revoke — 비활성화
    // =========================================================================

    @Nested
    @DisplayName("PUT /api/v1/api-keys/{id}/revoke — API Key 비활성화")
    class RevokeApiKeyTest {

        @Test
        @DisplayName("존재하는 API Key를 비활성화하면 200을 반환한다")
        void revokeApiKey_existingKey_returns200() throws Exception {
            // given
            Long keyId = createApiKeyForUser(userAId, "revoke-target", "STANDARD");

            // when & then
            mockMvc.perform(put(API_KEYS_BASE + "/" + keyId + "/revoke")
                            .header("X-User-Id", userAId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));
        }

        @Test
        @DisplayName("비활성화 후 목록에서 enabled=false로 표시된다")
        void revokeApiKey_afterRevoke_enabledIsFalse() throws Exception {
            // given
            Long keyId = createApiKeyForUser(userAId, "will-be-revoked", "STANDARD");
            mockMvc.perform(put(API_KEYS_BASE + "/" + keyId + "/revoke")
                    .header("X-User-Id", userAId));

            // when: 목록 조회
            // then: enabled=false
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].enabled").value(false));
        }

        @Test
        @DisplayName("존재하지 않는 API Key ID로 비활성화 시 404를 반환한다")
        void revokeApiKey_nonExistentId_returns404() throws Exception {
            mockMvc.perform(put(API_KEYS_BASE + "/99999/revoke")
                            .header("X-User-Id", userAId))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("다른 사용자의 키를 revoke 시도 시 403을 반환한다 — 소유권 검증")
        void revokeApiKey_otherUserKey_returns403() throws Exception {
            // given: A의 API Key 생성
            Long aKeyId = createApiKeyForUser(userAId, "a-secret-key", "PREMIUM");

            // given: B 가입 (userId = 2)
            SignupRequest bSignup = new SignupRequest("userb2@example.com", "pw!", "B2");
            mockMvc.perform(post(AUTH_BASE + "/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(bSignup)));
            Long userBId = 2L;

            // when: B가 A의 키 ID를 알고 revoke 시도
            // then: 소유권 검증으로 403 반환
            mockMvc.perform(put(API_KEYS_BASE + "/" + aKeyId + "/revoke")
                            .header("X-User-Id", userBId))
                    .andExpect(status().isForbidden());

            // 확인: A의 키가 여전히 enabled 상태인지
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(jsonPath("$.data[0].enabled").value(true));
        }

        @Test
        @DisplayName("숫자가 아닌 ID로 비활성화 시도 시 4xx를 반환한다")
        void revokeApiKey_nonNumericId_returns4xx() throws Exception {
            mockMvc.perform(put(API_KEYS_BASE + "/not-a-number/revoke")
                            .header("X-User-Id", userAId))
                    .andExpect(status().is4xxClientError());
        }
    }

    // =========================================================================
    // DELETE /api/v1/api-keys/{id} — 삭제
    // =========================================================================

    @Nested
    @DisplayName("DELETE /api/v1/api-keys/{id} — API Key 삭제")
    class DeleteApiKeyTest {

        @Test
        @DisplayName("존재하는 API Key 삭제 시 204를 반환한다")
        void deleteApiKey_existingKey_returns204() throws Exception {
            // given
            Long keyId = createApiKeyForUser(userAId, "delete-target", "STANDARD");

            // when & then
            mockMvc.perform(delete(API_KEYS_BASE + "/" + keyId)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("삭제 후 목록에서 해당 키가 사라진다")
        void deleteApiKey_afterDelete_notInList() throws Exception {
            // given
            Long keyId = createApiKeyForUser(userAId, "gone-key", "STANDARD");
            mockMvc.perform(delete(API_KEYS_BASE + "/" + keyId)
                    .header("X-User-Id", userAId));

            // when: 목록 조회
            // then: 빈 배열
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").isEmpty());
        }

        @Test
        @DisplayName("존재하지 않는 API Key ID로 삭제 시 404를 반환한다")
        void deleteApiKey_nonExistentId_returns404() throws Exception {
            mockMvc.perform(delete(API_KEYS_BASE + "/99999")
                            .header("X-User-Id", userAId))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("이미 삭제된 API Key를 재삭제 시 404를 반환한다 — 멱등성 없음")
        void deleteApiKey_alreadyDeleted_returns404() throws Exception {
            // given: 키 생성 및 삭제
            Long keyId = createApiKeyForUser(userAId, "already-gone", "STANDARD");
            mockMvc.perform(delete(API_KEYS_BASE + "/" + keyId)
                    .header("X-User-Id", userAId));

            // when: 재삭제
            // then: 이미 없으므로 404
            mockMvc.perform(delete(API_KEYS_BASE + "/" + keyId)
                            .header("X-User-Id", userAId))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("다른 사용자의 키를 삭제 시도 시 403을 반환한다 — 소유권 검증")
        void deleteApiKey_otherUserKey_returns403() throws Exception {
            // given: A의 키
            Long aKeyId = createApiKeyForUser(userAId, "a-key-to-delete", "STANDARD");

            // given: B 가입
            SignupRequest bSignup = new SignupRequest("userb3@example.com", "pw!", "B3");
            mockMvc.perform(post(AUTH_BASE + "/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(bSignup)));
            Long userBId = 2L;

            // when: B가 A의 키 삭제 시도
            // then: 소유권 검증으로 403 반환
            mockMvc.perform(delete(API_KEYS_BASE + "/" + aKeyId)
                            .header("X-User-Id", userBId))
                    .andExpect(status().isForbidden());

            // 확인: A의 키가 여전히 존재하는지
            mockMvc.perform(get(API_KEYS_BASE)
                            .header("X-User-Id", userAId))
                    .andExpect(jsonPath("$.data[0].name").value("a-key-to-delete"));
        }

        @Test
        @DisplayName("숫자가 아닌 ID로 삭제 시 4xx를 반환한다")
        void deleteApiKey_nonNumericId_returns4xx() throws Exception {
            mockMvc.perform(delete(API_KEYS_BASE + "/not-a-number")
                            .header("X-User-Id", userAId))
                    .andExpect(status().is4xxClientError());
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private Long createApiKeyForUser(Long userId, String name, String tier) throws Exception {
        ApiKeyRequest request = new ApiKeyRequest(name, null, tier);
        MvcResult result = mockMvc.perform(post(API_KEYS_BASE)
                        .header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asLong();
    }
}
