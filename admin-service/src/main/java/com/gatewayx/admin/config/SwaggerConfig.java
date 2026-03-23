package com.gatewayx.admin.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Admin Service API",
                version = "1.0",
                description = "Route management, rate limit policies, circuit breaker config, and audit logs",
                contact = @Contact(name = "GatewayX Team")
        )
)
public class SwaggerConfig {

    @Bean
    public GroupedOpenApi routeApi() {
        return GroupedOpenApi.builder()
                .group("routes")
                .displayName("Route Management API")
                .pathsToMatch("/api/v1/admin/routes/**")
                .build();
    }

    @Bean
    public GroupedOpenApi auditApi() {
        return GroupedOpenApi.builder()
                .group("audit-logs")
                .displayName("Audit Log API")
                .pathsToMatch("/api/v1/admin/audit-logs/**")
                .build();
    }

    @Bean
    public GroupedOpenApi rateLimitApi() {
        return GroupedOpenApi.builder()
                .group("rate-limits")
                .displayName("Rate Limit Policy API")
                .pathsToMatch("/api/v1/admin/rate-limits/**")
                .build();
    }

    @Bean
    public GroupedOpenApi circuitBreakerApi() {
        return GroupedOpenApi.builder()
                .group("circuit-breakers")
                .displayName("Circuit Breaker Config API")
                .pathsToMatch("/api/v1/admin/circuit-breakers/**")
                .build();
    }

    @Bean
    public GroupedOpenApi monitoringApi() {
        return GroupedOpenApi.builder()
                .group("monitoring")
                .displayName("Monitoring SSE API")
                .pathsToMatch("/api/v1/admin/monitoring/**")
                .build();
    }
}
