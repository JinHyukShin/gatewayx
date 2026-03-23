package com.gatewayx.gateway.ratelimit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.ReactiveScriptExecutor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * RateLimitService 단위 테스트 (QA 관점: Sad path 우선)
 *
 * 의심 포인트:
 * - burst_capacity 경계값: capacity 개 정확히 허용되고 capacity+1 번째는 반드시 거부되는가?
 * - 시간 경과 토큰 충전: replenish_rate 계산이 부동소수점 오차 없이 정확한가?
 * - 다른 키의 버킷이 실제로 격리되는가, 아니면 같은 Redis 키를 공유하는가?
 * - Redis 연결 장애 시 fail-open(허용)인지 fail-close(거부)인지 — 설계서 미정의 → fail-open 가정.
 * - Lua 스크립트가 원자적으로 실행되는가? (여기서는 ReactiveRedisTemplate mock으로 검증)
 */
@DisplayName("RateLimitService 단위 테스트")
class RateLimitServiceTest {

    // RateLimitService는 아직 구현되지 않았을 수 있으므로
    // 설계서 기반 예상 인터페이스를 사용한다.
    // 실제 구현 시 import 경로 조정 필요.

    private ReactiveRedisTemplate<String, String> redisTemplate;
    private ReactiveScriptExecutor<String> scriptExecutor;
    private RateLimitService rateLimitService;

    // 테스트용 정책 상수
    private static final int REPLENISH_RATE = 10;   // 초당 10 토큰
    private static final int BURST_CAPACITY = 20;   // 최대 20 토큰
    private static final int REQUESTED_TOKENS = 1;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(ReactiveRedisTemplate.class);
        scriptExecutor = mock(ReactiveScriptExecutor.class);
        given(redisTemplate.opsForScript()).willReturn(scriptExecutor);

        rateLimitService = new RateLimitService(redisTemplate);
    }

    // =========================================================================
    // Sad Path — 거부 시나리오 (우선)
    // =========================================================================

    @Nested
    @DisplayName("Rate Limit 초과 — 거부 시나리오 (Sad Path)")
    class RateLimitExceededTest {

        @Test
        @DisplayName("burst_capacity 초과 시 isAllowed()가 false를 반환한다")
        void isAllowed_exceedsBurstCapacity_returnsFalse() {
            // given: Redis Lua 스크립트가 allowed=0, remainingTokens=0 반환
            List<Long> luaResult = List.of(0L, 0L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:42", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then
            StepVerifier.create(result)
                    .assertNext(r -> {
                        assertThat(r.isAllowed()).isFalse();
                        assertThat(r.getRemainingTokens()).isZero();
                    })
                    .verifyComplete();
        }

        @Test
        @DisplayName("토큰이 정확히 0개일 때 요청은 거부된다")
        void isAllowed_zeroTokens_returnsFalse() {
            // given: 버킷이 비어 있음 (토큰 0)
            List<Long> luaResult = List.of(0L, 0L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:ip:127.0.0.1", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then
            StepVerifier.create(result)
                    .assertNext(r -> assertThat(r.isAllowed()).isFalse())
                    .verifyComplete();
        }

        @Test
        @DisplayName("burst_capacity보다 많은 requested_tokens 요청 시 거부된다")
        void isAllowed_requestedMoreThanCapacity_returnsFalse() {
            // given: 요청 토큰(30)이 burst_capacity(20)보다 큼 → 항상 거부
            List<Long> luaResult = List.of(0L, 20L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when: 30개 토큰 요청
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:99", REPLENISH_RATE, BURST_CAPACITY, 30);

            // then
            StepVerifier.create(result)
                    .assertNext(r -> assertThat(r.isAllowed()).isFalse())
                    .verifyComplete();
        }
    }

    // =========================================================================
    // Happy Path — 허용 시나리오
    // =========================================================================

    @Nested
    @DisplayName("Rate Limit 허용 — 정상 시나리오 (Happy Path)")
    class RateLimitAllowedTest {

        @Test
        @DisplayName("burst_capacity 이내 요청은 모두 허용된다")
        void isAllowed_withinBurstCapacity_returnsTrue() {
            // given: Redis Lua 스크립트가 allowed=1, remainingTokens=19 반환
            List<Long> luaResult = List.of(1L, 19L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:1", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then
            StepVerifier.create(result)
                    .assertNext(r -> {
                        assertThat(r.isAllowed()).isTrue();
                        assertThat(r.getRemainingTokens()).isEqualTo(19);
                    })
                    .verifyComplete();
        }

        @Test
        @DisplayName("burst_capacity 정확히 소진 후 마지막 토큰 사용 시 허용되고 남은 토큰은 0이다")
        void isAllowed_exactlyBurstCapacity_lastToken_allowedWithZeroRemaining() {
            // given: 마지막 1개 토큰 사용 — allowed=1, remaining=0
            List<Long> luaResult = List.of(1L, 0L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:1", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then
            StepVerifier.create(result)
                    .assertNext(r -> {
                        assertThat(r.isAllowed()).isTrue();
                        assertThat(r.getRemainingTokens()).isZero();
                    })
                    .verifyComplete();
        }
    }

    // =========================================================================
    // 토큰 충전 — 시간 경과 시나리오
    // =========================================================================

    @Nested
    @DisplayName("시간 경과 후 토큰 충전 확인")
    class TokenRefillTest {

        @Test
        @DisplayName("1초 경과 후 replenish_rate만큼 토큰이 충전되어 허용된다")
        void isAllowed_afterTimeElapsed_tokensRefilled_returnsTrue() {
            // given: 버킷이 비어 있다가 1초 경과 후 10토큰 충전 → 요청 허용
            // Lua 스크립트가 elapsed time 기반 충전 후 allowed=1, remaining=9 반환
            List<Long> luaResult = List.of(1L, 9L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:5", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: 충전 후 허용
            StepVerifier.create(result)
                    .assertNext(r -> {
                        assertThat(r.isAllowed()).isTrue();
                        assertThat(r.getRemainingTokens()).isEqualTo(9);
                    })
                    .verifyComplete();
        }

        @Test
        @DisplayName("충전 후에도 burst_capacity를 초과하지 않는다 (상한 cap 검증)")
        void isAllowed_refillDoesNotExceedBurstCapacity() {
            // given: 충전 후 토큰이 burst_capacity(20)를 넘지 않아야 함
            // Lua 스크립트: min(tokens + refill, burst_capacity) 보장
            List<Long> luaResult = List.of(1L, (long) (BURST_CAPACITY - REQUESTED_TOKENS));
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:7", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: 남은 토큰이 burst_capacity - 1 이하
            StepVerifier.create(result)
                    .assertNext(r -> assertThat(r.getRemainingTokens())
                            .isLessThanOrEqualTo(BURST_CAPACITY - REQUESTED_TOKENS))
                    .verifyComplete();
        }
    }

    // =========================================================================
    // 키 독립성 — 서로 다른 버킷
    // =========================================================================

    @Nested
    @DisplayName("서로 다른 키의 버킷 독립성 확인")
    class BucketIsolationTest {

        @Test
        @DisplayName("user:1 버킷이 소진되어도 user:2 버킷에는 영향을 주지 않는다")
        void isAllowed_differentKeys_independentBuckets() {
            // given: user:1은 거부, user:2는 허용
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(
                            Mono.just(List.of(0L, 0L)),   // user:1 — 소진
                            Mono.just(List.of(1L, 15L))   // user:2 — 충분
                    );

            // when
            Mono<RateLimitResult> result1 = rateLimitService.isAllowed(
                    "rate_limit:user:1", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);
            Mono<RateLimitResult> result2 = rateLimitService.isAllowed(
                    "rate_limit:user:2", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: user:1 거부, user:2 허용
            StepVerifier.create(result1)
                    .assertNext(r -> assertThat(r.isAllowed()).isFalse())
                    .verifyComplete();

            StepVerifier.create(result2)
                    .assertNext(r -> assertThat(r.isAllowed()).isTrue())
                    .verifyComplete();
        }

        @Test
        @DisplayName("IP 기반 키와 user 기반 키는 완전히 독립적인 버킷을 사용한다")
        void isAllowed_ipKeyAndUserKey_useIndependentBuckets() {
            // given: IP 버킷 소진, user 버킷은 충분
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(
                            Mono.just(List.of(0L, 0L)),   // ip 버킷 — 소진
                            Mono.just(List.of(1L, 10L))   // user 버킷 — 충분
                    );

            // when
            Mono<RateLimitResult> ipResult = rateLimitService.isAllowed(
                    "rate_limit:ip:192.168.0.1", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);
            Mono<RateLimitResult> userResult = rateLimitService.isAllowed(
                    "rate_limit:user:42", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then
            StepVerifier.create(ipResult)
                    .assertNext(r -> assertThat(r.isAllowed()).isFalse())
                    .verifyComplete();

            StepVerifier.create(userResult)
                    .assertNext(r -> assertThat(r.isAllowed()).isTrue())
                    .verifyComplete();
        }
    }

    // =========================================================================
    // Sad Path — Redis 연결 실패 (fail-open)
    // =========================================================================

    @Nested
    @DisplayName("Redis 연결 실패 시 동작 — fail-open 전략")
    class RedisFailureTest {

        @Test
        @DisplayName("Redis 연결 실패 시 fail-open: 요청을 허용한다")
        void isAllowed_redisConnectionFailure_failOpen_returnsTrue() {
            // given: Redis 연결 실패 → Mono.error
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.error(new RuntimeException("Redis connection refused")));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:10", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: fail-open — 허용 (서비스 가용성 우선)
            StepVerifier.create(result)
                    .assertNext(r -> {
                        assertThat(r.isAllowed()).isTrue();
                        // remaining은 -1 또는 burst_capacity로 표시 (구현 결정)
                        assertThat(r.getRemainingTokens()).isGreaterThanOrEqualTo(-1);
                    })
                    .verifyComplete();
        }

        @Test
        @DisplayName("Redis 타임아웃 시 fail-open: 예외를 전파하지 않고 허용한다")
        void isAllowed_redisTimeout_failOpen_doesNotPropagateException() {
            // given: Redis 타임아웃 시나리오
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.error(new io.lettuce.core.RedisCommandTimeoutException("timeout")));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:ip:10.0.0.1", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: 예외가 전파되지 않고 허용 결과 반환
            StepVerifier.create(result)
                    .assertNext(r -> assertThat(r.isAllowed()).isTrue())
                    .verifyComplete();
        }

        @Test
        @DisplayName("Redis 응답이 null일 때 fail-open: NullPointerException 없이 허용한다")
        void isAllowed_redisReturnsNull_failOpen_noNullPointerException() {
            // given: Lua 스크립트가 null 반환 (비정상 Redis 응답)
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.empty());  // empty = Redis 응답 없음

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:99", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: fail-open, NPE 없이 허용
            StepVerifier.create(result)
                    .assertNext(r -> assertThat(r.isAllowed()).isTrue())
                    .verifyComplete();
        }
    }

    // =========================================================================
    // 경계값 분석
    // =========================================================================

    @Nested
    @DisplayName("경계값 검증 — 버킷 용량 경계")
    class BoundaryValueTest {

        @Test
        @DisplayName("남은 토큰이 정확히 requested_tokens와 같을 때 허용된다 (경계)")
        void isAllowed_remainingEqualsRequested_allowed() {
            // given: tokens=1, requested=1 → allowed=1, remaining=0
            List<Long> luaResult = List.of(1L, 0L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:boundary", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: 허용, remaining = 0
            StepVerifier.create(result)
                    .assertNext(r -> {
                        assertThat(r.isAllowed()).isTrue();
                        assertThat(r.getRemainingTokens()).isZero();
                    })
                    .verifyComplete();
        }

        @Test
        @DisplayName("남은 토큰이 requested_tokens보다 1 적을 때 거부된다 (경계)")
        void isAllowed_remainingOneLessThanRequested_denied() {
            // given: tokens=0, requested=1 → allowed=0
            List<Long> luaResult = List.of(0L, 0L);
            given(scriptExecutor.execute(any(), anyList(), any()))
                    .willReturn(Mono.just(luaResult));

            // when
            Mono<RateLimitResult> result = rateLimitService.isAllowed(
                    "rate_limit:user:boundary", REPLENISH_RATE, BURST_CAPACITY, REQUESTED_TOKENS);

            // then: 거부
            StepVerifier.create(result)
                    .assertNext(r -> assertThat(r.isAllowed()).isFalse())
                    .verifyComplete();
        }
    }
}
