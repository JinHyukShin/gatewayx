package com.gatewayx.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * LoggingFilter 단위 테스트
 *
 * 테스트 시나리오:
 * 1. 요청 통과 시 로그가 기록되는지 확인 (로그 캡처)
 * 2. 로그에 requestId(전체 UUID)가 포함되는지 확인
 * 3. 로그에 HTTP 메서드와 경로가 포함되는지 확인
 * 4. filter 체인이 정상적으로 통과되는지 확인
 * 5. filter order 값 확인 (-10)
 *
 * 의심 포인트:
 * - chain.filter()가 에러를 반환하면 응답 로그도 정상 기록되는가?
 * - requestId가 매 요청마다 고유한가?
 * - 경로가 null이면 NPE 발생하는가?
 */
@DisplayName("LoggingFilter 단위 테스트")
class LoggingFilterTest {

    private final LoggingFilter filter = new LoggingFilter();

    // Logback 로그 캡처 헬퍼
    private ListAppender<ILoggingEvent> captureLogsFrom(Class<?> loggerClass) {
        Logger logger = (Logger) LoggerFactory.getLogger(loggerClass);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private MockServerWebExchange buildExchange(String method, String path) {
        MockServerHttpRequest request = MockServerHttpRequest
                .method(HttpMethod.valueOf(method), "http://localhost" + path)
                .build();
        return MockServerWebExchange.from(request);
    }

    // -------------------------------------------------------------------------
    // Happy Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("요청 통과 시 로깅 확인")
    class LoggingOnRequestPassTest {

        @Test
        @DisplayName("GET 요청 통과 시 로그가 최소 1건 이상 기록되어야 한다")
        void filter_getRequest_logsAtLeastOneEntry() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            assertThat(appender.list).isNotEmpty();
        }

        @Test
        @DisplayName("POST 요청 통과 시 로그에 POST 문자열이 포함되어야 한다")
        void filter_postRequest_logsContainPost() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("POST", "/api/v1/products");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            boolean containsPost = appender.list.stream()
                    .anyMatch(e -> e.getFormattedMessage().contains("POST"));
            assertThat(containsPost).isTrue();
        }

        @Test
        @DisplayName("요청 경로가 로그에 포함되어야 한다")
        void filter_logsContainRequestPath() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/users/me");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            boolean containsPath = appender.list.stream()
                    .anyMatch(e -> e.getFormattedMessage().contains("/api/v1/users/me"));
            assertThat(containsPath).isTrue();
        }

        @Test
        @DisplayName("filter 체인이 완료되면 응답 로그도 기록되어야 한다 (로그 2건 이상)")
        void filter_chainCompletes_twoLogEntries() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("GET", "/health");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            // 시작 로그 + 완료 로그 최소 2건
            assertThat(appender.list).hasSizeGreaterThanOrEqualTo(2);
        }
    }

    @Nested
    @DisplayName("요청 ID (UUID) 생성 확인")
    class RequestIdGenerationTest {

        private static final Pattern FULL_UUID_PATTERN =
                Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

        @Test
        @DisplayName("로그 메시지에 전체 UUID requestId가 포함되어야 한다")
        void filter_logsContainRequestId() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("GET", "/test");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            // 첫 로그 메시지에서 전체 UUID 패턴 확인
            String firstLog = appender.list.get(0).getFormattedMessage();
            assertThat(firstLog).containsPattern(FULL_UUID_PATTERN);
        }

        @Test
        @DisplayName("두 요청의 requestId가 서로 달라야 한다 (고유성)")
        void filter_twoRequests_differentRequestIds() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);
            GatewayFilterChain chain = ex -> Mono.empty();

            MockServerWebExchange exchange1 = buildExchange("GET", "/req1");
            MockServerWebExchange exchange2 = buildExchange("GET", "/req2");

            StepVerifier.create(filter.filter(exchange1, chain)).verifyComplete();
            int firstReqLogCount = appender.list.size();

            StepVerifier.create(filter.filter(exchange2, chain)).verifyComplete();

            // 각 요청에서 첫 번째 로그를 비교하여 requestId 추출
            String log1 = appender.list.get(0).getFormattedMessage();
            String log2 = appender.list.get(firstReqLogCount).getFormattedMessage();

            // [requestId] 형식에서 추출 — 두 값이 달라야 함
            // 포맷: "[xxxxxxxx] METHOD PATH - started"
            String id1 = log1.substring(log1.indexOf("[") + 1, log1.indexOf("]"));
            String id2 = log2.substring(log2.indexOf("[") + 1, log2.indexOf("]"));

            assertThat(id1).isNotEqualTo(id2);
        }

        @Test
        @DisplayName("requestId는 전체 UUID 형식(36자)이어야 한다")
        void filter_requestId_isFullUuid() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("DELETE", "/api/v1/items/1");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            String firstLog = appender.list.get(0).getFormattedMessage();
            // "[xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx] ..." 구조에서 id 추출
            String id = firstLog.substring(firstLog.indexOf("[") + 1, firstLog.indexOf("]"));
            assertThat(id).hasSize(36);
            assertThat(id).containsPattern(FULL_UUID_PATTERN);
        }
    }

    // -------------------------------------------------------------------------
    // Sad Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("filter 체인 동작 확인")
    class FilterChainBehaviorTest {

        @Test
        @DisplayName("chain.filter()가 에러를 반환해도 filter Mono는 에러를 전파해야 한다")
        void filter_chainErrors_errorPropagated() {
            MockServerWebExchange exchange = buildExchange("GET", "/error-path");
            GatewayFilterChain chain = ex -> Mono.error(new RuntimeException("downstream 오류"));

            StepVerifier.create(filter.filter(exchange, chain))
                    .expectError(RuntimeException.class)
                    .verify();
        }

        @Test
        @DisplayName("filter getOrder()는 -10을 반환해야 한다")
        void filter_getOrder_returnsMinus10() {
            assertThat(filter.getOrder()).isEqualTo(-10);
        }

        @Test
        @DisplayName("연속된 여러 요청을 처리해도 필터가 정상 동작해야 한다")
        void filter_multipleConsecutiveRequests_allComplete() {
            GatewayFilterChain chain = ex -> Mono.empty();

            for (int i = 0; i < 5; i++) {
                MockServerWebExchange exchange = buildExchange("GET", "/req/" + i);
                StepVerifier.create(filter.filter(exchange, chain))
                        .verifyComplete();
            }
        }
    }

    @Nested
    @DisplayName("로그 포맷 확인")
    class LogFormatTest {

        @Test
        @DisplayName("시작 로그에 'started' 문자열이 포함되어야 한다")
        void filter_startLog_containsStarted() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("GET", "/api/test");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            String firstLog = appender.list.get(0).getFormattedMessage();
            assertThat(firstLog).contains("started");
        }

        @Test
        @DisplayName("완료 로그에 응답 시간(ms)이 포함되어야 한다")
        void filter_completionLog_containsDurationMs() {
            ListAppender<ILoggingEvent> appender = captureLogsFrom(LoggingFilter.class);

            MockServerWebExchange exchange = buildExchange("GET", "/api/test");
            GatewayFilterChain chain = ex -> Mono.empty();

            StepVerifier.create(filter.filter(exchange, chain))
                    .verifyComplete();

            // 마지막 로그에 'ms' 포함 여부 확인
            List<ILoggingEvent> logs = appender.list;
            String lastLog = logs.get(logs.size() - 1).getFormattedMessage();
            assertThat(lastLog).contains("ms");
        }
    }
}
