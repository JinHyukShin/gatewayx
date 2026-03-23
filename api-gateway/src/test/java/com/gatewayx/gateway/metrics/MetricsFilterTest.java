package com.gatewayx.gateway.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MetricsFilter 단위 테스트 (QA 관점: Sad Path 우선)
 *
 * Sprint 4: Micrometer 커스텀 메트릭 수집 검증
 *
 * 설계서 기준 수집 메트릭:
 *   - gateway_requests_total (Counter) — service, method, status 라벨
 *   - gateway_request_duration (Histogram/Timer) — 요청 처리 시간
 *
 * 의심 포인트:
 * - 요청 완료 후 counter가 정확히 1 증가하는가, 아니면 비동기 타이밍 문제로 0인가?
 * - 다른 service 라벨이 다른 counter를 생성하는가, 아니면 같은 counter를 공유하는가?
 * - 응답 시간(Timer) 기록이 0ms 이상인지 확인.
 * - 동일 서비스의 다른 status(200 vs 500)는 다른 라벨로 기록되는가?
 * - counter가 항상 증가하는가 — 오류 응답(5xx)에서도 기록되는가?
 */
@DisplayName("MetricsFilter 단위 테스트")
class MetricsFilterTest {

    private MeterRegistry meterRegistry;
    private MetricsFilter metricsFilter;

    @BeforeEach
    void setUp() {
        // SimpleMeterRegistry: in-memory, 테스트에 적합
        meterRegistry = new SimpleMeterRegistry();
        metricsFilter = new MetricsFilter(meterRegistry);
    }

    // =========================================================================
    // gateway_requests_total 카운터 증가
    // =========================================================================

    @Nested
    @DisplayName("gateway_requests_total 카운터 증가 확인")
    class RequestCounterTest {

        @Test
        @DisplayName("요청 완료 시 gateway_requests_total 카운터가 1 증가한다")
        void filter_requestCompletes_counterIncreasedByOne() {
            // given
            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders",
                    "order-service", HttpStatus.OK);
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };

            // when
            StepVerifier.create(metricsFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: gateway_requests_total 카운터 1 증가
            double count = getCounterValue("gateway_requests_total",
                    "service", "order-service",
                    "method", "GET",
                    "status", "200");
            assertThat(count).isEqualTo(1.0);
        }

        @Test
        @DisplayName("동일 서비스에 요청 3회 시 카운터가 3이 된다")
        void filter_threeRequests_counterEquals3() {
            // given
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };

            // when: 3회 요청
            for (int i = 0; i < 3; i++) {
                MockServerWebExchange exchange = buildExchange("GET", "/api/v1/products",
                        "product-service", HttpStatus.OK);
                StepVerifier.create(metricsFilter.filter(exchange, chain))
                        .verifyComplete();
            }

            // then: 카운터 3
            double count = getCounterValue("gateway_requests_total",
                    "service", "product-service",
                    "method", "GET",
                    "status", "200");
            assertThat(count).isEqualTo(3.0);
        }

        @Test
        @DisplayName("5xx 오류 응답에서도 gateway_requests_total이 기록된다")
        void filter_errorResponse_counterStillRecorded() {
            // given: chain이 500 상태코드 설정
            MockServerWebExchange exchange = buildExchange("POST", "/api/v1/orders",
                    "order-service", HttpStatus.INTERNAL_SERVER_ERROR);
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR);
                return Mono.empty();
            };

            // when
            StepVerifier.create(metricsFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: 500 태그로도 카운터 기록
            double count = getCounterValue("gateway_requests_total",
                    "service", "order-service",
                    "method", "POST",
                    "status", "500");
            assertThat(count).isEqualTo(1.0);
        }

        @Test
        @DisplayName("요청 처리 전에는 카운터가 0이다 (초기 상태 확인)")
        void filter_beforeAnyRequest_counterIsZero() {
            // given: 아무 요청 없음

            // then: 카운터 초기값 0 (또는 미등록 → 기본값 0)
            double count = meterRegistry.find("gateway_requests_total")
                    .tag("service", "user-service")
                    .counter() == null ? 0.0 :
                    meterRegistry.find("gateway_requests_total")
                            .tag("service", "user-service")
                            .counter().count();
            assertThat(count).isZero();
        }
    }

    // =========================================================================
    // gateway_request_duration 응답 시간 기록
    // =========================================================================

    @Nested
    @DisplayName("gateway_request_duration 응답 시간 기록 확인")
    class ResponseTimeMetricTest {

        @Test
        @DisplayName("요청 완료 후 gateway_request_duration Timer에 1건 기록된다")
        void filter_requestCompletes_durationTimerRecorded() {
            // given
            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/users/me",
                    "user-service", HttpStatus.OK);
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };

            // when
            StepVerifier.create(metricsFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: Timer에 1건 기록
            Timer timer = meterRegistry.find("gateway_request_duration")
                    .tag("service", "user-service")
                    .timer();
            assertThat(timer).isNotNull();
            assertThat(timer.count()).isEqualTo(1L);
        }

        @Test
        @DisplayName("응답 시간(totalTime)이 0 이상이다")
        void filter_requestCompletes_durationIsNonNegative() {
            // given
            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/products",
                    "product-service", HttpStatus.OK);
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };

            // when
            StepVerifier.create(metricsFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: 응답 시간 >= 0
            Timer timer = meterRegistry.find("gateway_request_duration")
                    .tag("service", "product-service")
                    .timer();
            assertThat(timer).isNotNull();
            assertThat(timer.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS))
                    .isGreaterThanOrEqualTo(0.0);
        }

        @Test
        @DisplayName("다건 요청 시 Timer count가 요청 수만큼 증가한다")
        void filter_multipleRequests_timerCountMatchesRequestCount() {
            // given
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };
            int requestCount = 5;

            // when
            for (int i = 0; i < requestCount; i++) {
                MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders",
                        "order-service", HttpStatus.OK);
                StepVerifier.create(metricsFilter.filter(exchange, chain))
                        .verifyComplete();
            }

            // then: Timer count == 5
            Timer timer = meterRegistry.find("gateway_request_duration")
                    .tag("service", "order-service")
                    .timer();
            assertThat(timer).isNotNull();
            assertThat(timer.count()).isEqualTo(requestCount);
        }
    }

    // =========================================================================
    // 다른 서비스는 다른 태그로 기록
    // =========================================================================

    @Nested
    @DisplayName("서비스별 독립 태그 확인")
    class ServiceTagIsolationTest {

        @Test
        @DisplayName("order-service와 product-service는 서로 다른 태그로 기록된다")
        void filter_differentServices_differentTags() {
            // given
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };

            MockServerWebExchange orderExchange = buildExchange("GET", "/api/v1/orders",
                    "order-service", HttpStatus.OK);
            MockServerWebExchange productExchange = buildExchange("GET", "/api/v1/products",
                    "product-service", HttpStatus.OK);

            // when: 각 서비스에 1번씩 요청
            StepVerifier.create(metricsFilter.filter(orderExchange, chain)).verifyComplete();
            StepVerifier.create(metricsFilter.filter(productExchange, chain)).verifyComplete();

            // then: order-service 카운터 1, product-service 카운터 1 (서로 독립)
            double orderCount = getCounterValue("gateway_requests_total",
                    "service", "order-service", "method", "GET", "status", "200");
            double productCount = getCounterValue("gateway_requests_total",
                    "service", "product-service", "method", "GET", "status", "200");

            assertThat(orderCount).isEqualTo(1.0);
            assertThat(productCount).isEqualTo(1.0);
        }

        @Test
        @DisplayName("order-service 5회, product-service 2회 — 서로 독립적으로 집계된다")
        void filter_orderServiceFiveTimes_productServiceTwice_independentCounts() {
            // given
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };

            // when
            for (int i = 0; i < 5; i++) {
                MockServerWebExchange e = buildExchange("GET", "/api/v1/orders",
                        "order-service", HttpStatus.OK);
                StepVerifier.create(metricsFilter.filter(e, chain)).verifyComplete();
            }
            for (int i = 0; i < 2; i++) {
                MockServerWebExchange e = buildExchange("POST", "/api/v1/products",
                        "product-service", HttpStatus.OK);
                StepVerifier.create(metricsFilter.filter(e, chain)).verifyComplete();
            }

            // then
            double orderCount = getCounterValue("gateway_requests_total",
                    "service", "order-service", "method", "GET", "status", "200");
            double productCount = getCounterValue("gateway_requests_total",
                    "service", "product-service", "method", "POST", "status", "200");

            assertThat(orderCount).isEqualTo(5.0);
            assertThat(productCount).isEqualTo(2.0);
        }

        @Test
        @DisplayName("동일 서비스의 GET 200과 POST 201은 다른 태그 조합으로 기록된다")
        void filter_sameServiceDifferentMethodAndStatus_differentTagCombination() {
            // given: GET/200, POST/201
            GatewayFilterChain getChain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };
            GatewayFilterChain postChain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.CREATED);
                return Mono.empty();
            };

            MockServerWebExchange getExchange = buildExchange("GET", "/api/v1/orders",
                    "order-service", HttpStatus.OK);
            MockServerWebExchange postExchange = buildExchange("POST", "/api/v1/orders",
                    "order-service", HttpStatus.CREATED);

            // when
            StepVerifier.create(metricsFilter.filter(getExchange, getChain)).verifyComplete();
            StepVerifier.create(metricsFilter.filter(postExchange, postChain)).verifyComplete();

            // then: 서로 다른 태그 조합
            double getCount = getCounterValue("gateway_requests_total",
                    "service", "order-service", "method", "GET", "status", "200");
            double postCount = getCounterValue("gateway_requests_total",
                    "service", "order-service", "method", "POST", "status", "201");

            assertThat(getCount).isEqualTo(1.0);
            assertThat(postCount).isEqualTo(1.0);
        }

        @Test
        @DisplayName("user-service Timer와 order-service Timer는 독립적이다")
        void filter_differentServices_independentTimers() {
            // given
            GatewayFilterChain chain = ex -> {
                ex.getResponse().setStatusCode(HttpStatus.OK);
                return Mono.empty();
            };

            MockServerWebExchange userExchange = buildExchange("GET", "/api/v1/users/me",
                    "user-service", HttpStatus.OK);
            MockServerWebExchange orderExchange = buildExchange("GET", "/api/v1/orders",
                    "order-service", HttpStatus.OK);

            // when: user-service 2회, order-service 4회
            for (int i = 0; i < 2; i++) {
                StepVerifier.create(metricsFilter.filter(
                        buildExchange("GET", "/api/v1/users/me", "user-service", HttpStatus.OK),
                        chain)).verifyComplete();
            }
            for (int i = 0; i < 4; i++) {
                StepVerifier.create(metricsFilter.filter(
                        buildExchange("GET", "/api/v1/orders", "order-service", HttpStatus.OK),
                        chain)).verifyComplete();
            }

            // then: 각 Timer count 독립
            Timer userTimer = meterRegistry.find("gateway_request_duration")
                    .tag("service", "user-service").timer();
            Timer orderTimer = meterRegistry.find("gateway_request_duration")
                    .tag("service", "order-service").timer();

            assertThat(userTimer).isNotNull();
            assertThat(orderTimer).isNotNull();
            assertThat(userTimer.count()).isEqualTo(2L);
            assertThat(orderTimer.count()).isEqualTo(4L);
        }
    }

    // =========================================================================
    // Filter 설정 확인
    // =========================================================================

    @Nested
    @DisplayName("Filter 설정 값 검증")
    class FilterConfigTest {

        @Test
        @DisplayName("MetricsFilter는 GlobalFilter를 구현한다")
        void metricsFilter_implementsGlobalFilter() {
            assertThat(metricsFilter)
                    .isInstanceOf(org.springframework.cloud.gateway.filter.GlobalFilter.class);
        }
    }

    // =========================================================================
    // Helper
    // =========================================================================

    /**
     * 테스트용 MockServerWebExchange를 생성한다.
     * X-Service-Id 헤더를 통해 서비스 식별자를 전달한다.
     * (실제 구현에서 라우트 메타데이터 또는 헤더 방식에 따라 조정 가능)
     */
    private MockServerWebExchange buildExchange(String method, String path,
                                                String serviceId, HttpStatus expectedStatus) {
        MockServerHttpRequest request = MockServerHttpRequest
                .method(HttpMethod.valueOf(method), "http://localhost" + path)
                .header("X-Service-Id", serviceId)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        exchange.getResponse().setStatusCode(expectedStatus);
        return exchange;
    }

    /**
     * MeterRegistry에서 특정 태그 조합의 Counter 값을 조회한다.
     * 태그는 key-value 쌍으로 순서대로 전달한다.
     */
    private double getCounterValue(String name, String... tags) {
        io.micrometer.core.instrument.search.Search search = meterRegistry.find(name);
        for (int i = 0; i < tags.length; i += 2) {
            search = search.tag(tags[i], tags[i + 1]);
        }
        Counter counter = search.counter();
        return counter == null ? 0.0 : counter.count();
    }
}
