package com.gatewayx.common.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.common.dto.ApiResponse;
import com.gatewayx.common.dto.ErrorResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.*;

/**
 * GlobalExceptionHandler 및 ErrorCode 단위 테스트
 *
 * Spring Boot 없는 gateway-common 모듈이므로 MockMvc 대신
 * GlobalExceptionHandler를 직접 호출하여 반환값을 검증한다.
 *
 * 테스트 시나리오:
 * 1. BusinessException 각 ErrorCode별 HttpStatus 매핑 (Sad Path)
 * 2. 커스텀 메시지 전달 확인
 * 3. 알 수 없는 예외 → 500 + INTERNAL_ERROR (Sad Path)
 * 4. ErrorCode 각각의 HttpStatus 매핑 값 확인
 * 5. 응답 구조(success=false, error 필드, data=null) 확인
 *
 * 의심 포인트:
 * - ErrorCode에 새로운 코드가 추가됐는데 핸들러가 미처 처리 못하면?
 * - 응답에 스택 트레이스가 노출되면?
 * - BusinessException 메시지가 null이면?
 */
@DisplayName("GlobalExceptionHandler 단위 테스트")
class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
    }

    // -------------------------------------------------------------------------
    // BusinessException 처리
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("BusinessException 처리")
    class BusinessExceptionHandlingTest {

        @Test
        @DisplayName("INVALID_INPUT BusinessException → 400, code=INVALID_INPUT")
        void handleBusiness_invalidInput_returns400() {
            BusinessException ex = new BusinessException(ErrorCode.INVALID_INPUT);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().success()).isFalse();
            assertThat(response.getBody().error().code()).isEqualTo("INVALID_INPUT");
        }

        @Test
        @DisplayName("UNAUTHORIZED BusinessException → 401, code=UNAUTHORIZED")
        void handleBusiness_unauthorized_returns401() {
            BusinessException ex = new BusinessException(ErrorCode.UNAUTHORIZED);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(401);
            assertThat(response.getBody().error().code()).isEqualTo("UNAUTHORIZED");
        }

        @Test
        @DisplayName("FORBIDDEN BusinessException → 403, code=FORBIDDEN")
        void handleBusiness_forbidden_returns403() {
            BusinessException ex = new BusinessException(ErrorCode.FORBIDDEN);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(403);
            assertThat(response.getBody().error().code()).isEqualTo("FORBIDDEN");
        }

        @Test
        @DisplayName("NOT_FOUND BusinessException → 404, code=NOT_FOUND")
        void handleBusiness_notFound_returns404() {
            BusinessException ex = new BusinessException(ErrorCode.NOT_FOUND);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(404);
            assertThat(response.getBody().error().code()).isEqualTo("NOT_FOUND");
        }

        @Test
        @DisplayName("DUPLICATE BusinessException → 409, code=DUPLICATE")
        void handleBusiness_duplicate_returns409() {
            BusinessException ex = new BusinessException(ErrorCode.DUPLICATE);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(409);
            assertThat(response.getBody().error().code()).isEqualTo("DUPLICATE");
        }

        @Test
        @DisplayName("INTERNAL_ERROR BusinessException → 500, code=INTERNAL_ERROR")
        void handleBusiness_internalError_returns500() {
            BusinessException ex = new BusinessException(ErrorCode.INTERNAL_ERROR);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(500);
            assertThat(response.getBody().error().code()).isEqualTo("INTERNAL_ERROR");
        }

        @Test
        @DisplayName("커스텀 메시지가 있는 BusinessException — error.message에는 ErrorCode 기본 메시지가 반환된다 (상세 메시지는 로그에만)")
        void handleBusiness_customMessage_errorMessageUsesErrorCodeDefault() {
            String customMsg = "Order not found: 999";
            BusinessException ex = new BusinessException(ErrorCode.NOT_FOUND, customMsg);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            // 클라이언트에는 ErrorCode.getMessage() 기본 메시지가 반환되고, 상세 메시지는 로그에만 기록
            assertThat(response.getBody().error().message()).isEqualTo(ErrorCode.NOT_FOUND.getMessage());
        }

        @Test
        @DisplayName("BusinessException 응답에 data 필드는 null이어야 한다")
        void handleBusiness_dataIsAlwaysNull() {
            BusinessException ex = new BusinessException(ErrorCode.NOT_FOUND);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getBody().data()).isNull();
        }

        @Test
        @DisplayName("BusinessException 응답에 success=false여야 한다")
        void handleBusiness_successIsFalse() {
            BusinessException ex = new BusinessException(ErrorCode.FORBIDDEN);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getBody().success()).isFalse();
        }

        @Test
        @DisplayName("error.timestamp는 null이 아니어야 한다")
        void handleBusiness_timestampIsNotNull() {
            BusinessException ex = new BusinessException(ErrorCode.UNAUTHORIZED);
            ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

            assertThat(response.getBody().error().timestamp()).isNotNull();
        }

        @Test
        @DisplayName("모든 ErrorCode가 올바른 HttpStatus로 매핑되는지 일괄 검증")
        void handleBusiness_allErrorCodes_correctHttpStatus() {
            int[] expectedStatuses = {400, 401, 403, 404, 409, 500};
            ErrorCode[] codes = ErrorCode.values();

            assertThat(codes).hasSameSizeAs(new int[]{400, 401, 403, 404, 409, 500});

            for (ErrorCode code : codes) {
                BusinessException ex = new BusinessException(code);
                ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);
                assertThat(response.getStatusCode().value())
                        .as("ErrorCode %s should map to httpStatus %d", code, code.getHttpStatus())
                        .isEqualTo(code.getHttpStatus());
            }
        }
    }

    // -------------------------------------------------------------------------
    // 알 수 없는 예외 처리
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("알 수 없는 예외(Exception) 처리")
    class UnknownExceptionHandlingTest {

        @Test
        @DisplayName("RuntimeException 발생 시 500 + INTERNAL_ERROR 반환")
        void handleException_runtimeException_returns500() {
            Exception ex = new RuntimeException("예상치 못한 오류");
            ResponseEntity<ApiResponse<Void>> response = handler.handleException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(500);
            assertThat(response.getBody().success()).isFalse();
            assertThat(response.getBody().error().code()).isEqualTo("INTERNAL_ERROR");
        }

        @Test
        @DisplayName("NullPointerException 발생 시 내부 상세 노출 없이 500 반환")
        void handleException_npe_returns500WithoutInternalDetails() {
            Exception ex = new NullPointerException("null pointer");
            ResponseEntity<ApiResponse<Void>> response = handler.handleException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(500);
            // 스택 트레이스나 내부 예외 메시지가 응답에 포함되면 안 됨
            assertThat(response.getBody().error().message()).isEqualTo("Internal server error");
        }

        @Test
        @DisplayName("OutOfMemoryError 같은 Error 서브클래스 발생 시 500 반환")
        void handleException_outOfMemoryError_returns500() {
            Exception ex = new RuntimeException(new OutOfMemoryError("OOM"));
            ResponseEntity<ApiResponse<Void>> response = handler.handleException(ex);

            assertThat(response.getStatusCode().value()).isEqualTo(500);
            assertThat(response.getBody().error().code()).isEqualTo("INTERNAL_ERROR");
        }

        @Test
        @DisplayName("Exception 처리 시 data는 null이어야 한다")
        void handleException_dataIsNull() {
            Exception ex = new IllegalStateException("상태 이상");
            ResponseEntity<ApiResponse<Void>> response = handler.handleException(ex);

            assertThat(response.getBody().data()).isNull();
        }
    }

    // -------------------------------------------------------------------------
    // ErrorCode 매핑 확인
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("ErrorCode HttpStatus 매핑 확인")
    class ErrorCodeMappingTest {

        @Test
        @DisplayName("INVALID_INPUT → httpStatus=400, code=INVALID_INPUT")
        void errorCode_invalidInput() {
            assertThat(ErrorCode.INVALID_INPUT.getHttpStatus()).isEqualTo(400);
            assertThat(ErrorCode.INVALID_INPUT.getCode()).isEqualTo("INVALID_INPUT");
        }

        @Test
        @DisplayName("UNAUTHORIZED → httpStatus=401, code=UNAUTHORIZED")
        void errorCode_unauthorized() {
            assertThat(ErrorCode.UNAUTHORIZED.getHttpStatus()).isEqualTo(401);
            assertThat(ErrorCode.UNAUTHORIZED.getCode()).isEqualTo("UNAUTHORIZED");
        }

        @Test
        @DisplayName("FORBIDDEN → httpStatus=403, code=FORBIDDEN")
        void errorCode_forbidden() {
            assertThat(ErrorCode.FORBIDDEN.getHttpStatus()).isEqualTo(403);
            assertThat(ErrorCode.FORBIDDEN.getCode()).isEqualTo("FORBIDDEN");
        }

        @Test
        @DisplayName("NOT_FOUND → httpStatus=404, code=NOT_FOUND")
        void errorCode_notFound() {
            assertThat(ErrorCode.NOT_FOUND.getHttpStatus()).isEqualTo(404);
            assertThat(ErrorCode.NOT_FOUND.getCode()).isEqualTo("NOT_FOUND");
        }

        @Test
        @DisplayName("DUPLICATE → httpStatus=409, code=DUPLICATE")
        void errorCode_duplicate() {
            assertThat(ErrorCode.DUPLICATE.getHttpStatus()).isEqualTo(409);
            assertThat(ErrorCode.DUPLICATE.getCode()).isEqualTo("DUPLICATE");
        }

        @Test
        @DisplayName("INTERNAL_ERROR → httpStatus=500, code=INTERNAL_ERROR")
        void errorCode_internalError() {
            assertThat(ErrorCode.INTERNAL_ERROR.getHttpStatus()).isEqualTo(500);
            assertThat(ErrorCode.INTERNAL_ERROR.getCode()).isEqualTo("INTERNAL_ERROR");
        }

        @Test
        @DisplayName("ErrorCode.values() 전체에서 중복 httpStatus+code 없음")
        void errorCode_noDuplicateCodeStrings() {
            ErrorCode[] values = ErrorCode.values();
            long distinctCodes = java.util.Arrays.stream(values)
                    .map(ErrorCode::getCode)
                    .distinct()
                    .count();
            assertThat(distinctCodes).isEqualTo(values.length);
        }

        @Test
        @DisplayName("ErrorCode.getMessage()가 null/빈 문자열이 아니어야 한다")
        void errorCode_messageIsNotBlank() {
            for (ErrorCode code : ErrorCode.values()) {
                assertThat(code.getMessage())
                        .as("ErrorCode %s message should not be blank", code)
                        .isNotNull()
                        .isNotBlank();
            }
        }
    }
}
