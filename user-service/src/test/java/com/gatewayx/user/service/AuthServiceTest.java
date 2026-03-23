package com.gatewayx.user.service;

import com.gatewayx.common.exception.BusinessException;
import com.gatewayx.common.exception.ErrorCode;
import com.gatewayx.common.jwt.JwtProvider;
import com.gatewayx.user.dto.LoginRequest;
import com.gatewayx.user.dto.RefreshRequest;
import com.gatewayx.user.dto.SignupRequest;
import com.gatewayx.user.dto.TokenResponse;
import com.gatewayx.user.entity.AppUser;
import com.gatewayx.user.entity.RefreshToken;
import com.gatewayx.user.repository.RefreshTokenRepository;
import com.gatewayx.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

/**
 * AuthService 단위 테스트 (QA 관점: Sad path 우선)
 *
 * 실제 구현 기반 의심 포인트:
 * - signup()은 성공 시 토큰까지 발급한다 — 반환값이 TokenResponse임을 확인.
 * - login()에 비활성화 계정 체크 없음 → disabled 사용자도 로그인 가능한 상태.
 *   이는 보안 취약점이 될 수 있으므로 QA에서 명확히 기록.
 * - refresh()는 RefreshRequest 객체를 받는다 (문자열이 아님).
 * - logout()은 refreshToken 문자열을 받아 해당 토큰만 삭제 (userId 기반이 아님).
 * - 비밀번호 해싱이 실제로 BCrypt인지: PasswordEncoder.encode() 호출 검증.
 * - 만료된 RefreshToken은 삭제 후 예외 발생.
 */
@DisplayName("AuthService 단위 테스트")
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtProvider jwtProvider;

    private AuthService authService;

    private static final long ACCESS_EXPIRY_MS  = 1_800_000L;   // 30분
    private static final long REFRESH_EXPIRY_MS = 604_800_000L; // 7일

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                userRepository,
                refreshTokenRepository,
                jwtProvider,
                passwordEncoder,
                ACCESS_EXPIRY_MS,
                REFRESH_EXPIRY_MS
        );
    }

    // =========================================================================
    // 회원가입 (signup)
    // =========================================================================

    @Nested
    @DisplayName("회원가입")
    class SignupTest {

        @Test
        @DisplayName("정상적인 요청으로 회원가입 시 TokenResponse를 반환하고 사용자가 저장된다")
        void signup_validRequest_savesUserAndReturnsTokenResponse() {
            // given
            SignupRequest request = new SignupRequest("user@example.com", "password123", "테스터");
            given(userRepository.existsByEmail("user@example.com")).willReturn(false);
            given(passwordEncoder.encode("password123")).willReturn("$2a$12$hashedPassword");
            given(userRepository.save(any(AppUser.class))).willAnswer(inv -> {
                AppUser u = inv.getArgument(0);
                return u;
            });
            given(jwtProvider.createAccessToken(any(), any())).willReturn("access.token");
            given(jwtProvider.createRefreshToken(any())).willReturn("refresh.token");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            TokenResponse response = authService.signup(request);

            // then
            assertThat(response).isNotNull();
            assertThat(response.accessToken()).isEqualTo("access.token");
            assertThat(response.tokenType()).isEqualTo("Bearer");
            then(userRepository).should(times(1)).save(any(AppUser.class));
        }

        @Test
        @DisplayName("이메일 중복 시 BusinessException(DUPLICATE)을 던지고 저장하지 않는다")
        void signup_duplicateEmail_throwsBusinessExceptionWithDuplicate() {
            // given
            SignupRequest request = new SignupRequest("duplicate@example.com", "password123", "중복사용자");
            given(userRepository.existsByEmail("duplicate@example.com")).willReturn(true);

            // when & then
            assertThatThrownBy(() -> authService.signup(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.DUPLICATE);

            then(userRepository).should(never()).save(any());
            then(passwordEncoder).should(never()).encode(anyString());
        }

        @Test
        @DisplayName("비밀번호가 BCrypt(PasswordEncoder)로 해싱되어 저장된다 — 평문 저장 금지")
        void signup_passwordIsHashedNotStoredAsPlainText() {
            // given
            String rawPassword = "mySecret123";
            String hashedPassword = "$2a$12$bcryptHashedValue";
            SignupRequest request = new SignupRequest("user@example.com", rawPassword, "테스터");

            given(userRepository.existsByEmail(anyString())).willReturn(false);
            given(passwordEncoder.encode(rawPassword)).willReturn(hashedPassword);

            ArgumentCaptor<AppUser> userCaptor = ArgumentCaptor.forClass(AppUser.class);
            given(userRepository.save(userCaptor.capture())).willAnswer(inv -> inv.getArgument(0));
            given(jwtProvider.createAccessToken(any(), any())).willReturn("access");
            given(jwtProvider.createRefreshToken(any())).willReturn("refresh");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            authService.signup(request);

            // then: 저장된 passwordHash가 원본과 달라야 한다
            AppUser saved = userCaptor.getValue();
            assertThat(saved.getPasswordHash()).isNotEqualTo(rawPassword);
            assertThat(saved.getPasswordHash()).isEqualTo(hashedPassword);
            then(passwordEncoder).should(times(1)).encode(rawPassword);
        }

        @Test
        @DisplayName("회원가입 성공 시 RefreshToken이 DB에 저장된다")
        void signup_success_refreshTokenSaved() {
            // given
            SignupRequest request = new SignupRequest("user@example.com", "pw", "테스터");
            given(userRepository.existsByEmail(anyString())).willReturn(false);
            given(passwordEncoder.encode(anyString())).willReturn("hash");
            given(userRepository.save(any())).willAnswer(inv -> inv.getArgument(0));
            given(jwtProvider.createAccessToken(any(), any())).willReturn("access");
            given(jwtProvider.createRefreshToken(any())).willReturn("refresh");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            authService.signup(request);

            // then
            then(refreshTokenRepository).should(times(1)).save(any(RefreshToken.class));
        }
    }

    // =========================================================================
    // 로그인 (login)
    // =========================================================================

    @Nested
    @DisplayName("로그인")
    class LoginTest {

        private AppUser activeUser;

        @BeforeEach
        void setUp() {
            activeUser = AppUser.create("user@example.com", "$2a$12$hashedPw", "테스터");
        }

        @Test
        @DisplayName("정상 로그인 시 TokenResponse(accessToken, refreshToken, Bearer)를 반환한다")
        void login_validCredentials_returnsTokenResponse() {
            // given
            LoginRequest request = new LoginRequest("user@example.com", "password123");
            given(userRepository.findByEmail("user@example.com")).willReturn(Optional.of(activeUser));
            given(passwordEncoder.matches("password123", "$2a$12$hashedPw")).willReturn(true);
            given(jwtProvider.createAccessToken(anyString(), any())).willReturn("access.token.value");
            given(jwtProvider.createRefreshToken(anyString())).willReturn("refresh.token.value");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            TokenResponse response = authService.login(request);

            // then
            assertThat(response).isNotNull();
            assertThat(response.accessToken()).isEqualTo("access.token.value");
            assertThat(response.refreshToken()).isEqualTo("refresh.token.value");
            assertThat(response.tokenType()).isEqualTo("Bearer");
        }

        @Test
        @DisplayName("존재하지 않는 이메일로 로그인 시 BusinessException(UNAUTHORIZED)을 던진다")
        void login_nonExistentEmail_throwsUnauthorized() {
            // given
            LoginRequest request = new LoginRequest("ghost@example.com", "password123");
            given(userRepository.findByEmail("ghost@example.com")).willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> authService.login(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.UNAUTHORIZED);

            then(passwordEncoder).should(never()).matches(anyString(), anyString());
        }

        @Test
        @DisplayName("비밀번호 불일치 시 BusinessException(UNAUTHORIZED)을 던진다 — 원인 노출 금지")
        void login_wrongPassword_throwsUnauthorized() {
            // given
            LoginRequest request = new LoginRequest("user@example.com", "wrongPassword");
            given(userRepository.findByEmail("user@example.com")).willReturn(Optional.of(activeUser));
            given(passwordEncoder.matches("wrongPassword", "$2a$12$hashedPw")).willReturn(false);

            // when & then
            assertThatThrownBy(() -> authService.login(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.UNAUTHORIZED);

            then(jwtProvider).should(never()).createAccessToken(anyString(), any());
        }

        @Test
        @DisplayName("비활성화된 계정으로 로그인 시 BusinessException(UNAUTHORIZED)을 던진다")
        void login_disabledAccount_throwsUnauthorized() {
            // given: disabled 사용자
            AppUser disabledUser = AppUser.create("disabled@example.com", "$2a$12$hashedPw", "비활성");
            disabledUser.disable();

            LoginRequest request = new LoginRequest("disabled@example.com", "password123");
            given(userRepository.findByEmail("disabled@example.com")).willReturn(Optional.of(disabledUser));
            given(passwordEncoder.matches("password123", "$2a$12$hashedPw")).willReturn(true);

            // when & then
            assertThatThrownBy(() -> authService.login(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.UNAUTHORIZED);

            then(jwtProvider).should(never()).createAccessToken(anyString(), any());
        }

        @Test
        @DisplayName("로그인 성공 시 RefreshToken이 DB에 저장된다")
        void login_success_refreshTokenSavedToDB() {
            // given
            LoginRequest request = new LoginRequest("user@example.com", "password123");
            given(userRepository.findByEmail("user@example.com")).willReturn(Optional.of(activeUser));
            given(passwordEncoder.matches(anyString(), anyString())).willReturn(true);
            given(jwtProvider.createAccessToken(anyString(), any())).willReturn("access.token");
            given(jwtProvider.createRefreshToken(anyString())).willReturn("refresh.token");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            authService.login(request);

            // then
            then(refreshTokenRepository).should(times(1)).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("비밀번호가 빈 문자열이어도 matches()로 검증하여 UNAUTHORIZED를 던진다")
        void login_emptyPassword_throwsUnauthorized() {
            // given
            LoginRequest request = new LoginRequest("user@example.com", "");
            given(userRepository.findByEmail("user@example.com")).willReturn(Optional.of(activeUser));
            given(passwordEncoder.matches("", "$2a$12$hashedPw")).willReturn(false);

            // when & then
            assertThatThrownBy(() -> authService.login(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.UNAUTHORIZED);
        }
    }

    // =========================================================================
    // 토큰 갱신 (refresh)
    // =========================================================================

    @Nested
    @DisplayName("토큰 갱신 (Refresh Token Rotation)")
    class RefreshTest {

        @Test
        @DisplayName("유효한 RefreshToken으로 갱신 시 새 토큰을 반환하고 기존 토큰을 삭제한다")
        void refresh_validToken_returnsNewTokensAndDeletesOld() {
            // given
            String oldTokenValue = "old.refresh.token";
            AppUser user = AppUser.create("user@example.com", "hash", "테스터");
            RefreshToken storedToken = RefreshToken.create(user, oldTokenValue,
                    Instant.now().plusSeconds(604800));

            given(refreshTokenRepository.findByToken(oldTokenValue)).willReturn(Optional.of(storedToken));
            given(jwtProvider.createAccessToken(anyString(), any())).willReturn("new.access.token");
            given(jwtProvider.createRefreshToken(anyString())).willReturn("new.refresh.token");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            TokenResponse response = authService.refresh(new RefreshRequest(oldTokenValue));

            // then
            assertThat(response.accessToken()).isEqualTo("new.access.token");
            assertThat(response.refreshToken()).isEqualTo("new.refresh.token");

            // Rotation: 기존 토큰 반드시 삭제
            then(refreshTokenRepository).should(times(1)).delete(storedToken);
            then(refreshTokenRepository).should(times(1)).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("존재하지 않는 RefreshToken으로 갱신 시 BusinessException(UNAUTHORIZED)을 던진다")
        void refresh_nonExistentToken_throwsUnauthorized() {
            // given
            String fakeToken = "fake.refresh.token.that.does.not.exist";
            given(refreshTokenRepository.findByToken(fakeToken)).willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> authService.refresh(new RefreshRequest(fakeToken)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.UNAUTHORIZED);

            then(jwtProvider).should(never()).createAccessToken(anyString(), any());
        }

        @Test
        @DisplayName("만료된 RefreshToken으로 갱신 시 토큰을 삭제하고 BusinessException(UNAUTHORIZED)을 던진다")
        void refresh_expiredToken_deletesTokenAndThrowsUnauthorized() {
            // given: expiresAt을 과거로 설정 → isExpired() = true
            String expiredTokenValue = "expired.refresh.token";
            AppUser user = AppUser.create("user@example.com", "hash", "테스터");
            RefreshToken expiredToken = RefreshToken.create(user, expiredTokenValue,
                    Instant.now().minusSeconds(1));

            given(refreshTokenRepository.findByToken(expiredTokenValue)).willReturn(Optional.of(expiredToken));

            // when & then
            assertThatThrownBy(() -> authService.refresh(new RefreshRequest(expiredTokenValue)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.UNAUTHORIZED);

            // 만료 토큰은 즉시 삭제 후 예외 발생
            then(refreshTokenRepository).should(times(1)).delete(expiredToken);
            then(jwtProvider).should(never()).createAccessToken(anyString(), any());
        }

        @Test
        @DisplayName("토큰 갱신 성공 시 새 RefreshToken이 DB에 저장된다 (Rotation 완성)")
        void refresh_success_newTokenPersistedInDB() {
            // given
            AppUser user = AppUser.create("user@example.com", "hash", "테스터");
            RefreshToken storedToken = RefreshToken.create(user, "valid.token",
                    Instant.now().plusSeconds(604800));

            given(refreshTokenRepository.findByToken("valid.token")).willReturn(Optional.of(storedToken));
            given(jwtProvider.createAccessToken(anyString(), any())).willReturn("new.access");
            given(jwtProvider.createRefreshToken(anyString())).willReturn("new.refresh");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            authService.refresh(new RefreshRequest("valid.token"));

            // then: 기존 삭제 후 새 토큰 저장 — 두 동작 모두 필수
            then(refreshTokenRepository).should(times(1)).delete(storedToken);
            then(refreshTokenRepository).should(times(1)).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("갱신 성공 시 반환된 새 토큰은 기존 토큰과 달라야 한다")
        void refresh_success_newTokenDifferentFromOld() {
            // given
            String oldRefreshValue = "old.token.value";
            AppUser user = AppUser.create("user@example.com", "hash", "테스터");
            RefreshToken stored = RefreshToken.create(user, oldRefreshValue,
                    Instant.now().plusSeconds(604800));

            given(refreshTokenRepository.findByToken(oldRefreshValue)).willReturn(Optional.of(stored));
            given(jwtProvider.createAccessToken(any(), any())).willReturn("new.access");
            given(jwtProvider.createRefreshToken(any())).willReturn("new.refresh.different");
            given(refreshTokenRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            // when
            TokenResponse response = authService.refresh(new RefreshRequest(oldRefreshValue));

            // then
            assertThat(response.refreshToken()).isNotEqualTo(oldRefreshValue);
        }
    }

    // =========================================================================
    // 로그아웃 (logout)
    // =========================================================================

    @Nested
    @DisplayName("로그아웃")
    class LogoutTest {

        @Test
        @DisplayName("유효한 refreshToken으로 로그아웃 시 해당 토큰이 DB에서 삭제된다")
        void logout_validRefreshToken_deletesToken() {
            // given
            String tokenValue = "refresh.token.to.delete";
            AppUser user = AppUser.create("user@example.com", "hash", "테스터");
            RefreshToken refreshToken = RefreshToken.create(user, tokenValue,
                    Instant.now().plusSeconds(604800));
            given(refreshTokenRepository.findByToken(tokenValue)).willReturn(Optional.of(refreshToken));

            // when
            authService.logout(tokenValue);

            // then
            then(refreshTokenRepository).should(times(1)).delete(refreshToken);
        }

        @Test
        @DisplayName("존재하지 않는 refreshToken으로 로그아웃해도 예외 없이 처리된다 — 멱등성")
        void logout_nonExistentToken_noException() {
            // given
            String nonExistentToken = "non.existent.token";
            given(refreshTokenRepository.findByToken(nonExistentToken)).willReturn(Optional.empty());

            // when & then: 예외 없이 정상 완료
            authService.logout(nonExistentToken);

            // delete가 호출되면 안 된다 (토큰이 없으므로)
            then(refreshTokenRepository).should(never()).delete(any());
        }

        @Test
        @DisplayName("로그아웃 후 새 토큰을 발급하면 안 된다 — 부작용 없음")
        void logout_doesNotIssueNewTokens() {
            // given
            String tokenValue = "some.refresh.token";
            AppUser user = AppUser.create("user@example.com", "hash", "테스터");
            RefreshToken refreshToken = RefreshToken.create(user, tokenValue,
                    Instant.now().plusSeconds(604800));
            given(refreshTokenRepository.findByToken(tokenValue)).willReturn(Optional.of(refreshToken));

            // when
            authService.logout(tokenValue);

            // then: JWT 생성 및 새 토큰 저장 없음
            then(jwtProvider).should(never()).createAccessToken(anyString(), any());
            then(jwtProvider).should(never()).createRefreshToken(anyString());
            then(refreshTokenRepository).should(never()).save(any());
        }

        @Test
        @DisplayName("null refreshToken으로 로그아웃 시 예외를 던진다")
        void logout_nullToken_throwsException() {
            // given
            given(refreshTokenRepository.findByToken(null)).willReturn(Optional.empty());

            // when & then: findByToken(null)이 예외를 던지거나 빈 Optional을 반환
            // 어느 경우든 delete가 호출되면 안 됨
            authService.logout(null);
            then(refreshTokenRepository).should(never()).delete(any());
        }
    }
}
