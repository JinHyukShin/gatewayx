package com.gatewayx.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * AuditFilter 전용 WebClient 설정.
 * admin-service의 감사 로그 저장 API를 호출하기 위한 WebClient Bean.
 */
@Configuration
public class AuditWebClientConfig {

    @Bean("auditWebClient")
    public WebClient auditWebClient(
            @Value("${audit.admin-service-url:http://localhost:8082}") String adminServiceUrl) {
        return WebClient.builder()
                .baseUrl(adminServiceUrl)
                .build();
    }
}
