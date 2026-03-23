package com.gatewayx.common.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * JwtProvider 단위 테스트
 *
 * 테스트 시나리오:
 * 1. 정상 토큰 생성/검증 (Happy Path)
 * 2. 만료된 토큰 처리 (Sad Path)
 * 3. 변조된 토큰 처리 (Sad Path)
 * 4. null/빈 문자열 입력 처리 (Sad Path - 경계값)
 * 5. 클레임 추출 정확성 검증
 * 6. 잔여 만료 시간 계산 정확성
 */
@DisplayName("JwtProvider 테스트")
class JwtProviderTest {

    // 최소 256비트(32바이트) 이상의 시크릿이어야 HMAC-SHA 계열에서 유효
    private static final String SECRET =
            "test-secret-key-that-is-at-least-256-bits-long-for-hmac-sha256";
    private static final long ACCESS_TOKEN_EXPIRY_MS = 1_800_000L;   // 30분
    private static final long REFRESH_TOKEN_EXPIRY_MS = 604_800_000L; // 7일

    private JwtProvider jwtProvider;

    @BeforeEach
    void setUp() {
        jwtProvider = new JwtProvider(SECRET, ACCESS_TOKEN_EXPIRY_MS, REFRESH_TOKEN_EXPIRY_MS);
    }

    // -------------------------------------------------------------------------
    // Happy Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Access Token 생성 및 검증")
    class AccessTokenTest {

        @Test
        @DisplayName("Access Token 생성 후 검증 성공")
        void createAndValidateAccessToken_success() {
            Map<String, Object> claims = Map.of(
                    "userId", 42L,
                    "email", "user@example.com",
                    "role", "USER"
            );

            String token = jwtProvider.createAccessToken("user@example.com", claims);
            Claims parsed = jwtProvider.validateAndGetClaims(token);

            assertThat(token).isNotNull().isNotBlank();
            assertThat(parsed.getSubject()).isEqualTo("user@example.com");
            assertThat(parsed.get("email", String.class)).isEqualTo("user@example.com");
            assertThat(parsed.get("role", String.class)).isEqualTo("USER");
        }

        @Test
        @DisplayName("클레임(userId, email, role) 추출이 정확해야 한다")
        void extractClaims_accurate() {
            long userId = 99L;
            String email = "extract@test.com";
            String role = "ADMIN";

            String token = jwtProvider.createAccessToken(email,
                    Map.of("userId", userId, "email", email, "role", role));
            Claims claims = jwtProvider.validateAndGetClaims(token);

            assertThat(claims.get("userId", Long.class)).isEqualTo(userId);
            assertThat(claims.get("email", String.class)).isEqualTo(email);
            assertThat(claims.get("role", String.class)).isEqualTo(role);
            assertThat(claims.getSubject()).isEqualTo(email);
        }

        @Test
        @DisplayName("Access Token 만료 시간이 설정값과 근사해야 한다")
        void accessTokenExpiry_isApproximatelyCorrect() {
            long beforeMs = System.currentTimeMillis();
            String token = jwtProvider.createAccessToken("u@u.com", Map.of());
            long afterMs = System.currentTimeMillis();

            Claims claims = jwtProvider.validateAndGetClaims(token);
            long expiresAt = claims.getExpiration().getTime();

            // 오차 허용: 최대 1초(1000ms)
            assertThat(expiresAt).isBetween(
                    beforeMs + ACCESS_TOKEN_EXPIRY_MS - 1000,
                    afterMs  + ACCESS_TOKEN_EXPIRY_MS + 1000
            );
        }
    }

    @Nested
    @DisplayName("Refresh Token 생성 및 검증")
    class RefreshTokenTest {

        @Test
        @DisplayName("Refresh Token 생성 후 유효성 확인 성공")
        void createAndValidateRefreshToken_success() {
            String token = jwtProvider.createRefreshToken("user@example.com");
            Claims claims = jwtProvider.validateAndGetClaims(token);

            assertThat(token).isNotNull().isNotBlank();
            assertThat(claims.getSubject()).isEqualTo("user@example.com");
            // Refresh Token은 추가 클레임이 없어야 한다
            assertThat(claims.get("email")).isNull();
            assertThat(claims.get("role")).isNull();
        }

        @Test
        @DisplayName("Refresh Token은 Access Token보다 만료 시간이 길어야 한다")
        void refreshToken_longerExpiryThanAccessToken() {
            String accessToken = jwtProvider.createAccessToken("u@u.com", Map.of());
            String refreshToken = jwtProvider.createRefreshToken("u@u.com");

            long accessExpiry = jwtProvider.getRemainingExpiration(accessToken);
            long refreshExpiry = jwtProvider.getRemainingExpiration(refreshToken);

            assertThat(refreshExpiry).isGreaterThan(accessExpiry);
        }
    }

    @Nested
    @DisplayName("getRemainingExpiration 정확성")
    class RemainingExpirationTest {

        @Test
        @DisplayName("잔여 만료 시간이 설정값보다 작고 0보다 커야 한다")
        void getRemainingExpiration_isWithinExpectedRange() {
            String token = jwtProvider.createAccessToken("u@u.com", Map.of());
            long remaining = jwtProvider.getRemainingExpiration(token);

            assertThat(remaining).isGreaterThan(0L);
            assertThat(remaining).isLessThanOrEqualTo(ACCESS_TOKEN_EXPIRY_MS);
        }

        @Test
        @DisplayName("만료 직전 토큰의 잔여 시간이 거의 0에 가까워야 한다")
        void getRemainingExpiration_nearlyExpired_isNearZero() throws InterruptedException {
            // 100ms만 유효한 토큰 생성
            JwtProvider shortLivedProvider = new JwtProvider(SECRET, 100L, 100L);
            String token = shortLivedProvider.createAccessToken("u@u.com", Map.of());
            Thread.sleep(50); // 50ms 경과 후

            long remaining = shortLivedProvider.getRemainingExpiration(token);
            assertThat(remaining).isGreaterThanOrEqualTo(0L);
            assertThat(remaining).isLessThan(100L);
        }
    }

    // -------------------------------------------------------------------------
    // Sad Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("만료된 토큰 처리")
    class ExpiredTokenTest {

        @Test
        @DisplayName("만료된 Access Token 검증 시 ExpiredJwtException 발생")
        void validateExpiredAccessToken_throwsExpiredJwtException() throws InterruptedException {
            // 1ms 만료 토큰
            JwtProvider shortProvider = new JwtProvider(SECRET, 1L, 1L);
            String expiredToken = shortProvider.createAccessToken("u@u.com", Map.of());
            Thread.sleep(10); // 확실히 만료

            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims(expiredToken))
                    .isInstanceOf(ExpiredJwtException.class)
                    .hasMessageContaining("JWT expired");
        }

        @Test
        @DisplayName("만료된 Refresh Token 검증 시 ExpiredJwtException 발생")
        void validateExpiredRefreshToken_throwsExpiredJwtException() throws InterruptedException {
            JwtProvider shortProvider = new JwtProvider(SECRET, 1L, 1L);
            String expiredToken = shortProvider.createRefreshToken("u@u.com");
            Thread.sleep(10);

            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims(expiredToken))
                    .isInstanceOf(ExpiredJwtException.class);
        }

        @Test
        @DisplayName("만료된 토큰의 getRemainingExpiration 호출 시 예외 발생")
        void getRemainingExpiration_onExpiredToken_throwsException() throws InterruptedException {
            JwtProvider shortProvider = new JwtProvider(SECRET, 1L, 1L);
            String expiredToken = shortProvider.createAccessToken("u@u.com", Map.of());
            Thread.sleep(10);

            assertThatThrownBy(() -> jwtProvider.getRemainingExpiration(expiredToken))
                    .isInstanceOf(ExpiredJwtException.class);
        }
    }

    @Nested
    @DisplayName("잘못된 서명 토큰 처리")
    class InvalidSignatureTest {

        @Test
        @DisplayName("다른 키로 서명한 토큰 검증 시 SignatureException 발생")
        void validateTokenWithDifferentKey_throwsSignatureException() {
            String differentSecret =
                    "completely-different-secret-key-at-least-256-bits-long-xxxxxxxxxxx";
            JwtProvider otherProvider = new JwtProvider(differentSecret, ACCESS_TOKEN_EXPIRY_MS, REFRESH_TOKEN_EXPIRY_MS);
            String tokenFromOtherKey = otherProvider.createAccessToken("u@u.com", Map.of());

            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims(tokenFromOtherKey))
                    .isInstanceOf(SignatureException.class);
        }

        @Test
        @DisplayName("서명 부분을 임의로 수정한 토큰 검증 시 SignatureException 발생")
        void validateTamperedSignature_throwsSignatureException() {
            String token = jwtProvider.createAccessToken("u@u.com", Map.of());
            // JWT는 header.payload.signature 구조 — 서명 부분 훼손
            String[] parts = token.split("\\.");
            String tamperedToken = parts[0] + "." + parts[1] + ".invalidsignatureXXXX";

            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims(tamperedToken))
                    .isInstanceOf(SignatureException.class);
        }

        @Test
        @DisplayName("페이로드를 임의로 수정한 토큰 검증 시 서명 불일치 예외 발생")
        void validateTamperedPayload_throwsSignatureException() {
            String token = jwtProvider.createAccessToken("u@u.com", Map.of("role", "USER"));
            String[] parts = token.split("\\.");
            // Base64로 인코딩된 페이로드를 임의의 값으로 교체
            String fakePayload = java.util.Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("{\"sub\":\"hacker\",\"role\":\"ADMIN\"}".getBytes());
            String tamperedToken = parts[0] + "." + fakePayload + "." + parts[2];

            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims(tamperedToken))
                    .isInstanceOf(SignatureException.class);
        }
    }

    @Nested
    @DisplayName("null/빈 문자열 토큰 처리 (경계값)")
    class NullAndEmptyTokenTest {

        @Test
        @DisplayName("null 토큰 검증 시 예외 발생")
        void validateNullToken_throwsException() {
            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims(null))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("빈 문자열 토큰 검증 시 예외 발생")
        void validateEmptyToken_throwsException() {
            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims(""))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("공백만 있는 토큰 검증 시 예외 발생")
        void validateBlankToken_throwsException() {
            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims("   "))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("헤더만 있는 토큰(점 구분자 없음) 검증 시 예외 발생")
        void validateMalformedToken_throwsMalformedJwtException() {
            assertThatThrownBy(() -> jwtProvider.validateAndGetClaims("not.a.valid"))
                    .isInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("완전히 임의의 문자열 토큰 검증 시 예외 발생")
        void validateRandomString_throwsException() {
            assertThatThrownBy(() ->
                    jwtProvider.validateAndGetClaims("this-is-not-a-jwt-at-all"))
                    .isInstanceOf(Exception.class);
        }
    }

    @Nested
    @DisplayName("subject(null/빈 문자열) 경계값 테스트")
    class SubjectBoundaryTest {

        @Test
        @DisplayName("빈 문자열 subject로 토큰 생성 후 검증 — subject가 빈 문자열이어야 한다")
        void createTokenWithEmptySubject_subjectIsEmpty() {
            String token = jwtProvider.createAccessToken("", Map.of());
            Claims claims = jwtProvider.validateAndGetClaims(token);
            // JWT 스펙상 빈 subject는 허용되지만, 서비스 레이어에서 별도 검증 필요
            assertThat(claims.getSubject()).isEqualTo("");
        }

        @Test
        @DisplayName("빈 클레임 Map으로 토큰 생성 후 검증 성공")
        void createTokenWithEmptyClaims_success() {
            String token = jwtProvider.createAccessToken("u@u.com", Map.of());
            Claims claims = jwtProvider.validateAndGetClaims(token);
            assertThat(claims.getSubject()).isEqualTo("u@u.com");
        }
    }
}
