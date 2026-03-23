package com.gatewayx.order.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Testcontainers 기반 PostgreSQL 통합 테스트 설정
 *
 * 테스트 시나리오:
 * - 실제 PostgreSQL 컨테이너를 사용하여 JPA/SQL 동작을 실환경과 동일하게 검증
 * - @DynamicPropertySource로 datasource URL/사용자/비밀번호를 Spring Context에 주입
 * - 컨테이너는 테스트 클래스 수명과 함께 관리됨 (자동 시작/종료)
 *
 * 의심 포인트:
 * - PostgreSQL 컨테이너가 준비되기 전에 Spring Context가 시작되면? → Testcontainers가 보장
 * - 포트 충돌? → 랜덤 포트 사용으로 해결
 * - ddl-auto: create-drop으로 스키마 자동 생성 (테스트용)
 */
@TestConfiguration
@Testcontainers
public class TestContainersConfig {

    @Container
    public static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("gatewayx_order_test")
                    .withUsername("test")
                    .withPassword("test")
                    .withReuse(false); // 테스트 간 격리 보장

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        // 컨테이너 시작 후 동적으로 프로퍼티 주입
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");

        // 테스트에서는 Hibernate가 스키마를 자동 생성하도록 설정
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.jpa.properties.hibernate.dialect",
                () -> "org.hibernate.dialect.PostgreSQLDialect");

        // Eureka 클라이언트 비활성화 (통합 테스트에서 Discovery Server 불필요)
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("eureka.client.register-with-eureka", () -> "false");
        registry.add("eureka.client.fetch-registry", () -> "false");
    }
}
