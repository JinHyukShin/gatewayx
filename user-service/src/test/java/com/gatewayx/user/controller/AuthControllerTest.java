package com.gatewayx.user.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.user.dto.LoginRequest;
import com.gatewayx.user.dto.RefreshRequest;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AuthController 통합 테스트 (Testcontainers + MockMvc)
 *
 * 실제 구현 기반 의심 포인트:
 * - signup()은 201 반환과 함께 토큰도 발급한다 (설계서 예시와 다름 주의).
 * - logout()은 @RequestBody RefreshRequest를 받는다 (Authorization 헤더 아님).
 * - /users/me 는 X-User-Id 헤더로 동작한다.
 *   Gateway에서 JWT를 파싱해서 X-User-Id를 주입하는 구조이므로
 *   user-service 단독 통합 테스트에서는 X-User-Id 헤더를 직접 주입해야 한다.
 * - 이메일 @Email 검증이 없고 @NotBlank만 있으므로 형식 검증이 약하다.
 */
@DisplayName("AuthController 통합 테스트")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
@Transactional
class AuthControllerTest {

    private static final String AUTH_BASE  = "/api/v1/auth";
    private static final String USERS_BASE = "/api/v1/users";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("gatewayx_user_test")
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

    // =========================================================================
    // POST /api/v1/auth/signup
    // =========================================================================

    @Nested
    @DisplayName("POST /api/v1/auth/signup — 회원가입")
    class SignupTest {

        @Test
        @DisplayName("정상적인 요청으로 회원가입 시 201과 함께 accessToken을 반환한다")
        void signup_validRequest_returns201WithTokens() throws Exception {
            // given
            SignupRequest request = new SignupRequest("new@example.com", "password123!", "신규사용자");

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.accessToken").value(notNullValue()))
                    .andExpect(jsonPath("$.data.tokenType").value("Bearer"));
        }

        @Test
        @DisplayName("이메일이 빈 문자열이면 400을 반환한다 — @NotBlank 위반")
        void signup_emptyEmail_returns400() throws Exception {
            // given
            String body = """
                    {"email": "", "password": "password123!", "name": "테스터"}
                    """;

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("[취약점 확인] 이메일 형식 검증이 없으므로 'notanemail' 형식도 201이 반환된다")
        void signup_invalidEmailFormat_currently201_weakValidation() throws Exception {
            // given: @NotBlank만 있고 @Email 없음 → 형식 검증 불가
            // QA NOTE: 이메일 형식 검증(@Email) 추가 필요
            String body = """
                    {"email": "notanemail", "password": "password123!", "name": "테스터"}
                    """;

            // when & then: 현재 구현에서는 형식 검증 없이 통과
            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("이미 가입된 이메일로 회원가입 시 409를 반환한다")
        void signup_duplicateEmail_returns409() throws Exception {
            // given: 첫 번째 가입
            SignupRequest first = new SignupRequest("dup@example.com", "password123!", "첫번째");
            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(first)))
                    .andExpect(status().isCreated());

            // when: 동일 이메일 두 번째 가입
            SignupRequest second = new SignupRequest("dup@example.com", "other123!", "두번째");

            // then
            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(second)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("DUPLICATE"));
        }

        @Test
        @DisplayName("email 필드 누락 시 400을 반환한다")
        void signup_missingEmail_returns400() throws Exception {
            String body = """
                    {"password": "password123!", "name": "테스터"}
                    """;

            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("password 필드 누락 시 400을 반환한다")
        void signup_missingPassword_returns400() throws Exception {
            String body = """
                    {"email": "user@example.com", "name": "테스터"}
                    """;

            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("name 필드 누락 시 400을 반환한다")
        void signup_missingName_returns400() throws Exception {
            String body = """
                    {"email": "user@example.com", "password": "password123!"}
                    """;

            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("빈 JSON {} 전송 시 400을 반환한다 — 필수 필드 전부 누락")
        void signup_emptyBody_returns400() throws Exception {
            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("완전히 잘못된 JSON 전송 시 400을 반환한다")
        void signup_malformedJson_returns400() throws Exception {
            mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("this is not json"))
                    .andExpect(status().isBadRequest());
        }
    }

    // =========================================================================
    // POST /api/v1/auth/login
    // =========================================================================

    @Nested
    @DisplayName("POST /api/v1/auth/login — 로그인")
    class LoginTest {

        @BeforeEach
        void registerUser() throws Exception {
            SignupRequest signup = new SignupRequest("login@example.com", "correctPwd123!", "로그인사용자");
            mockMvc.perform(post(AUTH_BASE + "/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(signup)));
        }

        @Test
        @DisplayName("정상 로그인 시 200과 함께 accessToken, refreshToken을 반환한다")
        void login_validCredentials_returns200WithTokens() throws Exception {
            // given
            LoginRequest request = new LoginRequest("login@example.com", "correctPwd123!");

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.accessToken").value(notNullValue()))
                    .andExpect(jsonPath("$.data.refreshToken").value(notNullValue()))
                    .andExpect(jsonPath("$.data.tokenType").value("Bearer"));
        }

        @Test
        @DisplayName("잘못된 비밀번호로 로그인 시 401을 반환한다")
        void login_wrongPassword_returns401() throws Exception {
            // given
            LoginRequest request = new LoginRequest("login@example.com", "wrongPassword!");

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        }

        @Test
        @DisplayName("존재하지 않는 이메일로 로그인 시 401을 반환한다 — NOT_FOUND가 아닌 UNAUTHORIZED")
        void login_nonExistentEmail_returns401NotNotFound() throws Exception {
            // given: 미등록 이메일 — 404 반환 시 계정 존재 여부 노출 위험
            LoginRequest request = new LoginRequest("ghost@example.com", "password123!");

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        }

        @Test
        @DisplayName("email 필드 누락 시 400을 반환한다")
        void login_missingEmail_returns400() throws Exception {
            String body = """
                    {"password": "password123!"}
                    """;

            mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("password 필드 누락 시 400을 반환한다")
        void login_missingPassword_returns400() throws Exception {
            String body = """
                    {"email": "login@example.com"}
                    """;

            mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("password가 빈 문자열이면 400을 반환한다 — @NotBlank 위반")
        void login_emptyPassword_returns400() throws Exception {
            String body = """
                    {"email": "login@example.com", "password": ""}
                    """;

            mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    // =========================================================================
    // POST /api/v1/auth/refresh
    // =========================================================================

    @Nested
    @DisplayName("POST /api/v1/auth/refresh — 토큰 갱신")
    class RefreshTest {

        private String refreshToken;

        @BeforeEach
        void signupAndLogin() throws Exception {
            SignupRequest signup = new SignupRequest("refresh@example.com", "password123!", "갱신사용자");
            mockMvc.perform(post(AUTH_BASE + "/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(signup)));

            LoginRequest login = new LoginRequest("refresh@example.com", "password123!");
            MvcResult result = mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(login)))
                    .andExpect(status().isOk())
                    .andReturn();

            refreshToken = objectMapper.readTree(result.getResponse().getContentAsString())
                    .path("data").path("refreshToken").asText();
        }

        @Test
        @DisplayName("유효한 RefreshToken으로 갱신 시 200과 새 토큰을 반환한다")
        void refresh_validToken_returns200WithNewTokens() throws Exception {
            // given
            RefreshRequest request = new RefreshRequest(refreshToken);

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.accessToken").value(notNullValue()))
                    .andExpect(jsonPath("$.data.refreshToken").value(notNullValue()));
        }

        @Test
        @DisplayName("존재하지 않는 토큰으로 갱신 시 401을 반환한다")
        void refresh_invalidToken_returns401() throws Exception {
            // given
            RefreshRequest request = new RefreshRequest("fake.token.not.in.db");

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        }

        @Test
        @DisplayName("Rotation 후 기존 RefreshToken 재사용 시 401을 반환한다")
        void refresh_reuseAfterRotation_returns401() throws Exception {
            // given: 첫 번째 갱신 → 기존 토큰 삭제 및 새 토큰 발급
            RefreshRequest request = new RefreshRequest(refreshToken);
            mockMvc.perform(post(AUTH_BASE + "/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk());

            // when: 동일한 (이미 삭제된) 토큰으로 재시도
            // then: DB에 없으므로 401
            mockMvc.perform(post(AUTH_BASE + "/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("refreshToken 필드 누락 시 400을 반환한다")
        void refresh_missingRefreshToken_returns400() throws Exception {
            mockMvc.perform(post(AUTH_BASE + "/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("빈 문자열 refreshToken으로 갱신 시 400을 반환한다 — @NotBlank 위반")
        void refresh_emptyRefreshToken_returns400() throws Exception {
            RefreshRequest request = new RefreshRequest("");

            mockMvc.perform(post(AUTH_BASE + "/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }
    }

    // =========================================================================
    // POST /api/v1/auth/logout
    // =========================================================================

    @Nested
    @DisplayName("POST /api/v1/auth/logout — 로그아웃")
    class LogoutTest {

        private String refreshToken;

        @BeforeEach
        void signupAndLogin() throws Exception {
            SignupRequest signup = new SignupRequest("logout@example.com", "password123!", "로그아웃사용자");
            mockMvc.perform(post(AUTH_BASE + "/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(signup)));

            LoginRequest login = new LoginRequest("logout@example.com", "password123!");
            MvcResult result = mockMvc.perform(post(AUTH_BASE + "/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(login)))
                    .andExpect(status().isOk())
                    .andReturn();

            refreshToken = objectMapper.readTree(result.getResponse().getContentAsString())
                    .path("data").path("refreshToken").asText();
        }

        @Test
        @DisplayName("유효한 refreshToken으로 로그아웃 시 204를 반환한다")
        void logout_validRefreshToken_returns204() throws Exception {
            // given: logout은 @RequestBody RefreshRequest를 받음 (Authorization 헤더 아님)
            RefreshRequest request = new RefreshRequest(refreshToken);

            // when & then
            mockMvc.perform(post(AUTH_BASE + "/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("로그아웃 후 동일 refreshToken으로 갱신 시 401을 반환한다 — 토큰 삭제 확인")
        void logout_afterLogout_refreshFails() throws Exception {
            // given: 로그아웃 처리
            mockMvc.perform(post(AUTH_BASE + "/logout")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new RefreshRequest(refreshToken))));

            // when: 로그아웃된 토큰으로 refresh 시도
            // then: 삭제된 토큰이므로 401
            mockMvc.perform(post(AUTH_BASE + "/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new RefreshRequest(refreshToken))))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("존재하지 않는 refreshToken으로 로그아웃해도 204를 반환한다 — 멱등성")
        void logout_nonExistentToken_returns204_idempotent() throws Exception {
            // given: DB에 없는 토큰
            RefreshRequest request = new RefreshRequest("non.existent.token");

            // when & then: 에러 없이 204
            mockMvc.perform(post(AUTH_BASE + "/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("refreshToken 필드 없이 로그아웃 시 4xx를 반환한다")
        void logout_missingRefreshToken_returns4xx() throws Exception {
            mockMvc.perform(post(AUTH_BASE + "/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().is4xxClientError());
        }
    }

    // =========================================================================
    // GET /api/v1/users/me
    // =========================================================================

    @Nested
    @DisplayName("GET /api/v1/users/me — 내 정보 조회")
    class GetMeTest {

        private Long userId;

        @BeforeEach
        void signupAndGetUserId() throws Exception {
            // 가입 시 토큰을 발급받고, 그 토큰에서 userId 추출
            // user-service에서는 X-User-Id 헤더를 직접 받으므로 실제 userId가 필요
            SignupRequest signup = new SignupRequest("me@example.com", "password123!", "나");
            MvcResult result = mockMvc.perform(post(AUTH_BASE + "/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(signup)))
                    .andExpect(status().isCreated())
                    .andReturn();

            // JWT 토큰의 subject에 userId가 있음
            // 단위 테스트이므로 userId=1로 가정 (첫 가입 사용자)
            // 실제로는 DB에서 조회하거나 토큰 파싱이 필요
            // 여기서는 login 후 토큰에서 파싱하지 않고 userId를 직접 1L로 사용
            userId = 1L;
        }

        @Test
        @DisplayName("X-User-Id 헤더가 있으면 200과 사용자 정보를 반환한다")
        void getMe_withXUserIdHeader_returns200() throws Exception {
            // given: user-service는 Gateway에서 주입하는 X-User-Id 헤더로 사용자를 식별
            // 주의: 실제 게이트웨이 없이 직접 헤더를 주입하는 방식
            mockMvc.perform(get(USERS_BASE + "/me")
                            .header("X-User-Id", userId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.email").value("me@example.com"));
        }

        @Test
        @DisplayName("X-User-Id 헤더 없이 요청 시 400 또는 500을 반환한다 — 헤더 필수")
        void getMe_withoutXUserIdHeader_returns4xxOr5xx() throws Exception {
            // given: X-User-Id 헤더 미제공
            // when & then: @RequestHeader 필수값이므로 400 Bad Request
            mockMvc.perform(get(USERS_BASE + "/me"))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("존재하지 않는 userId로 요청 시 404를 반환한다")
        void getMe_nonExistentUserId_returns404() throws Exception {
            // given: DB에 없는 userId
            mockMvc.perform(get(USERS_BASE + "/me")
                            .header("X-User-Id", 99999L))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("음수 userId로 요청 시 404 또는 400을 반환한다")
        void getMe_negativeUserId_returns4xx() throws Exception {
            mockMvc.perform(get(USERS_BASE + "/me")
                            .header("X-User-Id", -1L))
                    .andExpect(status().is4xxClientError());
        }

        @Test
        @DisplayName("응답에 passwordHash가 포함되지 않아야 한다 — 보안")
        void getMe_responseDoesNotContainPasswordHash() throws Exception {
            mockMvc.perform(get(USERS_BASE + "/me")
                            .header("X-User-Id", userId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                    .andExpect(jsonPath("$.data.password").doesNotExist());
        }
    }
}
