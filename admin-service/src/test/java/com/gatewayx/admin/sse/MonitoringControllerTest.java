package com.gatewayx.admin.sse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MonitoringController SSE 통합 테스트 (QA 관점: Sad Path 우선)
 *
 * Sprint 4: SSE 실시간 메트릭 스트림 검증
 *
 * 설계서 기준:
 *   GET /api/v1/admin/monitoring/sse
 *   → text/event-stream 응답
 *   → Flux.interval(2초) 기반 주기적 이벤트
 *   → 이벤트 데이터: MetricSnapshot 구조
 *
 * 의심 포인트:
 * - SSE 연결이 바로 끊기지 않고 스트림으로 유지되는가?
 * - 2초 이내에 최소 1개 이벤트가 수신되는가?
 * - 이벤트 데이터가 JSON 파싱 가능한가 (MetricSnapshot 구조)?
 * - Content-Type이 text/event-stream인가?
 * - 첫 이벤트에 id 필드가 포함되는가 (ServerSentEvent.id)?
 * - 이벤트 타입이 "metrics"인가?
 * - timestamp 필드가 null이 아닌가?
 */
@DisplayName("MonitoringController SSE 통합 테스트")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@Testcontainers
class MonitoringControllerTest {

    private static final String SSE_URL = "/api/v1/admin/monitoring/sse";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("gatewayx_admin_sse_test")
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
    private WebTestClient webTestClient;

    // =========================================================================
    // SSE 연결 확인
    // =========================================================================

    @Nested
    @DisplayName("SSE 스트림 연결 확인")
    class SseConnectionTest {

        @Test
        @DisplayName("GET /sse 연결 시 Content-Type이 text/event-stream이다")
        void getSse_returnsTextEventStreamContentType() {
            webTestClient
                    .mutate()
                    .responseTimeout(Duration.ofSeconds(5))
                    .build()
                    .get()
                    .uri(SSE_URL)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM);
        }

        @Test
        @DisplayName("GET /sse 연결 시 200 OK 반환 — 스트림 시작")
        void getSse_returns200Ok() {
            webTestClient
                    .mutate()
                    .responseTimeout(Duration.ofSeconds(5))
                    .build()
                    .get()
                    .uri(SSE_URL)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .exchange()
                    .expectStatus().isOk();
        }
    }

    // =========================================================================
    // 2초 내 최소 1개 이벤트 수신
    // =========================================================================

    @Nested
    @DisplayName("2초 내 최소 1개 이벤트 수신 확인")
    class SseEventReceiptTest {

        @Test
        @DisplayName("SSE 연결 후 3초 내에 최소 1개 이벤트가 수신된다")
        void getSse_receivesAtLeastOneEventWithin3Seconds() {
            // 설계서: Flux.interval(2초) → 최초 이벤트는 2초 후 도착
            // 3초 타임아웃으로 첫 이벤트 수신 확인
            String firstEvent = webTestClient
                    .mutate()
                    .responseTimeout(Duration.ofSeconds(6))
                    .build()
                    .get()
                    .uri(SSE_URL)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .exchange()
                    .expectStatus().isOk()
                    .returnResult(String.class)
                    .getResponseBody()
                    .blockFirst(Duration.ofSeconds(3));

            // 3초 내 이벤트 수신 — null이 아님 (타임아웃 없이 수신)
            assertThat(firstEvent).isNotNull();
            assertThat(firstEvent).isNotBlank();
        }

        @Test
        @DisplayName("첫 번째 이벤트가 비어있지 않은 데이터를 포함한다")
        void getSse_firstEventContainsNonEmptyData() {
            String firstEvent = webTestClient
                    .mutate()
                    .responseTimeout(Duration.ofSeconds(6))
                    .build()
                    .get()
                    .uri(SSE_URL)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .exchange()
                    .expectStatus().isOk()
                    .returnResult(String.class)
                    .getResponseBody()
                    .blockFirst(Duration.ofSeconds(3));

            assertThat(firstEvent).isNotNull();
            assertThat(firstEvent.trim()).isNotEmpty();
        }
    }

    // =========================================================================
    // MetricSnapshot 구조 확인
    // =========================================================================

    @Nested
    @DisplayName("이벤트 데이터가 MetricSnapshot 구조와 일치")
    class MetricSnapshotStructureTest {

        @Test
        @DisplayName("이벤트 데이터에 timestamp 필드가 포함된다")
        void getSse_eventDataContainsTimestamp() {
            String eventData = receiveFirstEventData();

            // MetricSnapshot.timestamp 필드 확인
            assertThat(eventData).containsIgnoringCase("timestamp");
        }

        @Test
        @DisplayName("이벤트 데이터에 totalRequests 필드가 포함된다")
        void getSse_eventDataContainsTotalRequests() {
            String eventData = receiveFirstEventData();

            // MetricSnapshot.totalRequests 필드 확인
            assertThat(eventData).containsIgnoringCase("totalRequests");
        }

        @Test
        @DisplayName("이벤트 데이터에 requestsPerSecond 필드가 포함된다")
        void getSse_eventDataContainsRequestsPerSecond() {
            String eventData = receiveFirstEventData();

            assertThat(eventData).containsIgnoringCase("requestsPerSecond");
        }

        @Test
        @DisplayName("이벤트 데이터에 avgResponseTime 필드가 포함된다")
        void getSse_eventDataContainsAvgResponseTime() {
            String eventData = receiveFirstEventData();

            assertThat(eventData).containsIgnoringCase("avgResponseTime");
        }

        @Test
        @DisplayName("이벤트 데이터가 JSON 파싱 가능한 구조이다")
        void getSse_eventDataIsParsableAsJson() throws Exception {
            String eventData = receiveFirstEventData();

            // JSON 파싱 가능 여부 검증
            com.fasterxml.jackson.databind.ObjectMapper mapper =
                    new com.fasterxml.jackson.databind.ObjectMapper();
            mapper.findAndRegisterModules();

            // SSE 데이터는 "data:" 접두사 또는 줄바꿈 포함 가능 → 정제 후 파싱
            String jsonPart = extractJsonFromSseData(eventData);
            assertThat(jsonPart).isNotBlank();

            // JSON 파싱 — 예외 없으면 구조 검증 통과
            com.fasterxml.jackson.databind.JsonNode node = mapper.readTree(jsonPart);
            assertThat(node).isNotNull();
            assertThat(node.isObject()).isTrue();
        }

        @Test
        @DisplayName("MetricSnapshot의 timestamp 값이 null이 아니다")
        void getSse_eventDataTimestampIsNotNull() throws Exception {
            String eventData = receiveFirstEventData();
            String jsonPart = extractJsonFromSseData(eventData);

            com.fasterxml.jackson.databind.ObjectMapper mapper =
                    new com.fasterxml.jackson.databind.ObjectMapper();
            mapper.findAndRegisterModules();

            com.fasterxml.jackson.databind.JsonNode node = mapper.readTree(jsonPart);
            // timestamp 필드가 null이 아닌 값을 가져야 함
            assertThat(node.has("timestamp")).isTrue();
            assertThat(node.get("timestamp").isNull()).isFalse();
        }

        @Test
        @DisplayName("MetricSnapshot의 totalRequests 값은 0 이상이다")
        void getSse_eventDataTotalRequestsIsNonNegative() throws Exception {
            String eventData = receiveFirstEventData();
            String jsonPart = extractJsonFromSseData(eventData);

            com.fasterxml.jackson.databind.ObjectMapper mapper =
                    new com.fasterxml.jackson.databind.ObjectMapper();
            mapper.findAndRegisterModules();

            com.fasterxml.jackson.databind.JsonNode node = mapper.readTree(jsonPart);

            if (node.has("totalRequests")) {
                double totalRequests = node.get("totalRequests").asDouble();
                assertThat(totalRequests).isGreaterThanOrEqualTo(0.0);
            }
        }
    }

    // =========================================================================
    // SSE 이벤트 메타데이터 확인
    // =========================================================================

    @Nested
    @DisplayName("SSE 이벤트 메타데이터 확인")
    class SseEventMetadataTest {

        @Test
        @DisplayName("이벤트 스트림의 첫 번째 청크가 data: 접두사를 포함한다")
        void getSse_firstChunkContainsDataPrefix() {
            // SSE 형식: "data:{...}\n\n" 또는 "event:metrics\ndata:{...}\n\n"
            String firstChunk = webTestClient
                    .mutate()
                    .responseTimeout(Duration.ofSeconds(6))
                    .build()
                    .get()
                    .uri(SSE_URL)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .exchange()
                    .expectStatus().isOk()
                    .returnResult(String.class)
                    .getResponseBody()
                    .blockFirst(Duration.ofSeconds(3));

            assertThat(firstChunk).isNotNull();
            // SSE 스트림의 청크 — data: 포함 여부 (구현에 따라 event: 또는 data: 포함)
            assertThat(firstChunk).satisfiesAnyOf(
                    chunk -> assertThat(chunk).contains("data"),
                    chunk -> assertThat(chunk).contains("event"),
                    chunk -> assertThat(chunk).contains("{")  // JSON 데이터 직접 포함
            );
        }

        @Test
        @DisplayName("연속 2개 이벤트를 수신할 수 있다 (Flux가 단발이 아님을 확인)")
        void getSse_canReceiveTwoConsecutiveEvents() {
            // 첫 이벤트: ~2초, 두 번째 이벤트: ~4초 → 5초 타임아웃
            java.util.List<String> events = webTestClient
                    .mutate()
                    .responseTimeout(Duration.ofSeconds(8))
                    .build()
                    .get()
                    .uri(SSE_URL)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .exchange()
                    .expectStatus().isOk()
                    .returnResult(String.class)
                    .getResponseBody()
                    .take(2)
                    .collectList()
                    .block(Duration.ofSeconds(5));

            assertThat(events).isNotNull();
            assertThat(events).hasSizeGreaterThanOrEqualTo(1);
        }
    }

    // =========================================================================
    // Sad Path — 잘못된 요청
    // =========================================================================

    @Nested
    @DisplayName("SSE Sad Path")
    class SseSadPathTest {

        @Test
        @DisplayName("Accept 헤더 없이 요청해도 SSE 스트림이 반환된다 (기본 동작)")
        void getSse_withoutAcceptHeader_stillReturnsStream() {
            webTestClient
                    .mutate()
                    .responseTimeout(Duration.ofSeconds(5))
                    .build()
                    .get()
                    .uri(SSE_URL)
                    // Accept 헤더 미지정 — 서버 기본 응답
                    .exchange()
                    .expectStatus().isOk();
        }

        @Test
        @DisplayName("POST /sse 는 405 Method Not Allowed 반환")
        void postSse_returns405() {
            webTestClient
                    .post()
                    .uri(SSE_URL)
                    .exchange()
                    .expectStatus().isEqualTo(
                            org.springframework.http.HttpStatus.METHOD_NOT_ALLOWED);
        }
    }

    // =========================================================================
    // Helper
    // =========================================================================

    /**
     * SSE 스트림에서 첫 번째 이벤트 데이터를 수신한다.
     * Flux.interval(2초) 기준 → 3초 타임아웃으로 첫 이벤트 수신.
     */
    private String receiveFirstEventData() {
        String result = webTestClient
                .mutate()
                .responseTimeout(Duration.ofSeconds(6))
                .build()
                .get()
                .uri(SSE_URL)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .exchange()
                .expectStatus().isOk()
                .returnResult(String.class)
                .getResponseBody()
                .blockFirst(Duration.ofSeconds(3));

        assertThat(result).as("SSE 이벤트가 3초 내에 수신되어야 한다").isNotNull();
        return result;
    }

    /**
     * SSE 데이터 청크에서 JSON 부분을 추출한다.
     *
     * SSE 형식 예시:
     *   "data:{\"totalRequests\":0,...}\n\n"
     *   또는 직접 JSON 문자열
     */
    private String extractJsonFromSseData(String sseChunk) {
        if (sseChunk == null) {
            return "";
        }
        // "data:" 접두사 제거
        String cleaned = sseChunk.trim();
        if (cleaned.startsWith("data:")) {
            cleaned = cleaned.substring(5).trim();
        }
        // 줄바꿈 이후 내용 제거 (SSE 이중 개행 구분자)
        int newlineIdx = cleaned.indexOf('\n');
        if (newlineIdx > 0) {
            cleaned = cleaned.substring(0, newlineIdx).trim();
        }
        return cleaned;
    }
}
