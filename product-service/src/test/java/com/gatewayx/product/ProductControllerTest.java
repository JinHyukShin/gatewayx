package com.gatewayx.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.product.dto.ProductRequest;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * ProductController 통합 테스트 (Testcontainers + MockMvc)
 *
 * 테스트 시나리오:
 * Happy Path:
 *   - POST /api/v1/products -- 정상 상품 등록 (201)
 *   - GET  /api/v1/products -- 목록 조회
 *   - GET  /api/v1/products/{id} -- 상세 조회 (200)
 *
 * Sad Path (의심병 환자의 시선 -- 뭐든 잘못될 수 있다):
 *   - 가격이 음수 → 400
 *   - 이름이 빈 문자열 → 400
 *   - 이름이 null → 400
 *   - 이름이 공백만 → 400
 *   - 없는 ID 조회 → 404
 *   - 음수 ID → 404
 *   - MAX_VALUE ID → 404
 *   - 재고가 음수 → 400
 *   - 빈 body → 400
 *   - 잘못된 JSON → 400
 */
@DisplayName("ProductController 통합 테스트")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
@Transactional
class ProductControllerTest {

    private static final String BASE_URL = "/api/v1/products";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("gatewayx_product_test")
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
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    // -------------------------------------------------------------------------
    // Happy Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("POST /api/v1/products -- 상품 등록")
    class CreateProductTest {

        @Test
        @DisplayName("정상 요청으로 상품 등록 시 201 반환, 응답에 id/name/price 포함")
        void createProduct_validRequest_returns201() throws Exception {
            ProductRequest request = new ProductRequest(
                    "무선 마우스", "편안한 그립감", new BigDecimal("45000.00"), 100);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.id").exists())
                    .andExpect(jsonPath("$.data.name").value("무선 마우스"))
                    .andExpect(jsonPath("$.data.price").value(45000.00))
                    .andExpect(jsonPath("$.data.stock").value(100));
        }

        @Test
        @DisplayName("description 없이(null) 상품 등록 성공 — 선택 필드")
        void createProduct_nullDescription_returns201() throws Exception {
            ProductRequest request = new ProductRequest("키보드", null, new BigDecimal("80000.00"), 50);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.name").value("키보드"));
        }

        @Test
        @DisplayName("가격 0원 상품 등록 성공 (@PositiveOrZero 허용)")
        void createProduct_zeroPrize_returns201() throws Exception {
            ProductRequest request = new ProductRequest("무료샘플", "공짜", BigDecimal.ZERO, 10);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.price").value(0));
        }

        @Test
        @DisplayName("재고 0인 상품 등록 성공 (@PositiveOrZero 허용)")
        void createProduct_zeroStock_returns201() throws Exception {
            ProductRequest request = new ProductRequest("품절상품", "곧 입고", new BigDecimal("10000.00"), 0);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.stock").value(0));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/products -- 상품 목록 조회")
    class GetProductsTest {

        @Test
        @DisplayName("데이터 없을 때 빈 배열 반환 (200)")
        void getProducts_noData_returnsEmptyList() throws Exception {
            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data").isEmpty());
        }

        @Test
        @DisplayName("상품 등록 후 목록 조회 — 등록한 항목 포함")
        void getProducts_withData_returnsRegisteredProducts() throws Exception {
            // given
            createTestProduct("모니터", new BigDecimal("350000.00"), 20);
            createTestProduct("헤드셋", new BigDecimal("120000.00"), 50);

            // when & then
            mockMvc.perform(get(BASE_URL))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(2)))
                    .andExpect(jsonPath("$.data[*].name", containsInAnyOrder("모니터", "헤드셋")));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/products/{id} -- 상품 상세 조회")
    class GetProductByIdTest {

        @Test
        @DisplayName("존재하는 상품 ID로 조회 시 200, 상세 정보 일치")
        void getProductById_existingId_returns200() throws Exception {
            // given
            String resp = mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new ProductRequest("스피커", "고음질", new BigDecimal("75000.00"), 30))))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();

            Long id = objectMapper.readTree(resp).path("data").path("id").asLong();

            // when & then
            mockMvc.perform(get(BASE_URL + "/" + id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(id))
                    .andExpect(jsonPath("$.data.name").value("스피커"))
                    .andExpect(jsonPath("$.data.price").value(75000.00));
        }

        // ------------------------------------------------------------------
        // Sad Path
        // ------------------------------------------------------------------

        @Test
        @DisplayName("없는 ID(9999999) 조회 시 404 반환")
        void getProductById_nonExistentId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/9999999"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        }

        @Test
        @DisplayName("음수 ID(-1) 조회 시 404 반환")
        void getProductById_negativeId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/-1"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Long.MAX_VALUE ID 조회 시 404 반환")
        void getProductById_maxLongId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/" + Long.MAX_VALUE))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("0 ID 조회 시 404 반환")
        void getProductById_zeroId_returns404() throws Exception {
            mockMvc.perform(get(BASE_URL + "/0"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("문자열 ID(abc) 조회 시 4xx 반환")
        void getProductById_stringId_returns4xx() throws Exception {
            mockMvc.perform(get(BASE_URL + "/abc"))
                    .andExpect(status().is4xxClientError());
        }
    }

    // -------------------------------------------------------------------------
    // Sad Path -- 유효성 검사
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("POST /api/v1/products -- 유효성 검사 실패 (Sad Path)")
    class CreateProductValidationTest {

        @Test
        @DisplayName("이름이 빈 문자열일 때 400 반환")
        void createProduct_emptyName_returns400() throws Exception {
            ProductRequest request = new ProductRequest("", "설명", new BigDecimal("10000.00"), 10);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }

        @Test
        @DisplayName("이름이 null일 때 400 반환")
        void createProduct_nullName_returns400() throws Exception {
            ProductRequest request = new ProductRequest(null, "설명", new BigDecimal("10000.00"), 10);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("이름이 공백만 있을 때 400 반환 (@NotBlank 위반)")
        void createProduct_blankName_returns400() throws Exception {
            ProductRequest request = new ProductRequest("   ", "설명", new BigDecimal("10000.00"), 10);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("가격이 음수(-1)일 때 400 반환 (@PositiveOrZero 위반)")
        void createProduct_negativePrice_returns400() throws Exception {
            ProductRequest request = new ProductRequest("상품", "설명", new BigDecimal("-1.00"), 10);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }

        @Test
        @DisplayName("가격이 매우 큰 음수(-9999999)일 때 400 반환")
        void createProduct_largeNegativePrice_returns400() throws Exception {
            ProductRequest request = new ProductRequest("상품", "설명", new BigDecimal("-9999999.00"), 10);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("재고가 음수일 때 400 반환 (@PositiveOrZero 위반)")
        void createProduct_negativeStock_returns400() throws Exception {
            ProductRequest request = new ProductRequest("상품", "설명", new BigDecimal("10000.00"), -1);

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("price 누락 시 400 반환")
        void createProduct_missingPrice_returns400() throws Exception {
            String body = """
                    {"name": "상품", "stock": 10}
                    """;

            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("빈 JSON {} 전송 시 400 반환 (필수 필드 전부 누락)")
        void createProduct_emptyJsonBody_returns400() throws Exception {
            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("완전히 잘못된 JSON 전송 시 400 반환")
        void createProduct_malformedJson_returns400() throws Exception {
            mockMvc.perform(post(BASE_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("invalid json content"))
                    .andExpect(status().isBadRequest());
        }
    }

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    private void createTestProduct(String name, BigDecimal price, int stock) throws Exception {
        mockMvc.perform(post(BASE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new ProductRequest(name, null, price, stock))));
    }
}
