package com.gatewayx.common.dto;

import com.gatewayx.common.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

/**
 * ApiResponse 단위 테스트
 *
 * 테스트 시나리오:
 * 1. ApiResponse.success(data) 구조 — success=true, data 존재, error=null
 * 2. ApiResponse.success() (데이터 없음) — success=true, data=null, error=null
 * 3. ApiResponse.error(errorCode) 구조 — success=false, error 존재, data=null
 * 4. null data/null errorCode 경계값 처리
 */
@DisplayName("ApiResponse 구조 테스트")
class ApiResponseTest {

    // -------------------------------------------------------------------------
    // Happy Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("ApiResponse.success(data) 구조 확인")
    class SuccessWithDataTest {

        @Test
        @DisplayName("success=true, data가 전달한 객체와 동일해야 한다")
        void success_withData_successTrueAndDataSet() {
            String data = "hello";
            ApiResponse<String> response = ApiResponse.success(data);

            assertThat(response.success()).isTrue();
            assertThat(response.data()).isEqualTo("hello");
            assertThat(response.error()).isNull();
        }

        @Test
        @DisplayName("Integer 타입 data 정상 반환")
        void success_withIntegerData_returnsCorrectly() {
            ApiResponse<Integer> response = ApiResponse.success(42);

            assertThat(response.success()).isTrue();
            assertThat(response.data()).isEqualTo(42);
        }

        @Test
        @DisplayName("List 타입 data 정상 반환")
        void success_withListData_returnsCorrectly() {
            var list = java.util.List.of("a", "b", "c");
            ApiResponse<java.util.List<String>> response = ApiResponse.success(list);

            assertThat(response.success()).isTrue();
            assertThat(response.data()).containsExactly("a", "b", "c");
        }

        @Test
        @DisplayName("빈 List data도 정상 반환 (빈 목록이 null이 되면 안 된다)")
        void success_withEmptyList_dataIsEmptyNotNull() {
            ApiResponse<java.util.List<String>> response = ApiResponse.success(java.util.List.of());

            assertThat(response.success()).isTrue();
            assertThat(response.data()).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("ApiResponse.success() — 데이터 없는 성공")
    class SuccessWithoutDataTest {

        @Test
        @DisplayName("success=true, data=null, error=null")
        void success_noData_allNullExceptSuccess() {
            ApiResponse<Void> response = ApiResponse.success();

            assertThat(response.success()).isTrue();
            assertThat(response.data()).isNull();
            assertThat(response.error()).isNull();
        }
    }

    // -------------------------------------------------------------------------
    // Sad Path
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("ApiResponse.error(ErrorResponse) 구조 확인")
    class ErrorResponseTest {

        @Test
        @DisplayName("success=false, error 필드가 채워지고, data=null이어야 한다")
        void error_withErrorResponse_successFalseAndErrorSet() {
            ErrorResponse errorResponse = ErrorResponse.of(
                    ErrorCode.NOT_FOUND.getCode(),
                    ErrorCode.NOT_FOUND.getMessage()
            );

            ApiResponse<Void> response = ApiResponse.error(errorResponse);

            assertThat(response.success()).isFalse();
            assertThat(response.data()).isNull();
            assertThat(response.error()).isNotNull();
            assertThat(response.error().code()).isEqualTo("NOT_FOUND");
            assertThat(response.error().message()).isEqualTo("Resource not found");
        }

        @Test
        @DisplayName("error(code, message) 팩토리 메서드 — 코드와 메시지 일치")
        void error_withCodeAndMessage_errorFieldsMatch() {
            ApiResponse<Void> response = ApiResponse.error("CUSTOM_CODE", "custom message");

            assertThat(response.success()).isFalse();
            assertThat(response.error().code()).isEqualTo("CUSTOM_CODE");
            assertThat(response.error().message()).isEqualTo("custom message");
        }

        @Test
        @DisplayName("error timestamp는 null이 아니어야 한다")
        void error_timestampIsNotNull() {
            ErrorResponse errorResponse = ErrorResponse.of("CODE", "msg");
            ApiResponse<Void> response = ApiResponse.error(errorResponse);

            assertThat(response.error().timestamp()).isNotNull();
        }

        @Test
        @DisplayName("UNAUTHORIZED ErrorCode 기반 error 응답 구조 확인")
        void error_unauthorizedErrorCode_correctStructure() {
            ErrorResponse errorResponse = ErrorResponse.of(
                    ErrorCode.UNAUTHORIZED.getCode(),
                    ErrorCode.UNAUTHORIZED.getMessage()
            );
            ApiResponse<Void> response = ApiResponse.error(errorResponse);

            assertThat(response.success()).isFalse();
            assertThat(response.error().code()).isEqualTo("UNAUTHORIZED");
            assertThat(response.error().message()).isEqualTo("Unauthorized");
        }

        @Test
        @DisplayName("FORBIDDEN ErrorCode 기반 error 응답 구조 확인")
        void error_forbiddenErrorCode_correctStructure() {
            ErrorResponse errorResponse = ErrorResponse.of(
                    ErrorCode.FORBIDDEN.getCode(),
                    ErrorCode.FORBIDDEN.getMessage()
            );
            ApiResponse<Void> response = ApiResponse.error(errorResponse);

            assertThat(response.success()).isFalse();
            assertThat(response.error().code()).isEqualTo("FORBIDDEN");
        }
    }

    @Nested
    @DisplayName("null 데이터 경계값 처리")
    class NullBoundaryTest {

        @Test
        @DisplayName("null data를 success로 감싸면 data는 null이어야 한다")
        void success_withNullData_dataShouldBeNull() {
            ApiResponse<String> response = ApiResponse.success((String) null);

            assertThat(response.success()).isTrue();
            assertThat(response.data()).isNull();
            assertThat(response.error()).isNull();
        }

        @Test
        @DisplayName("success 응답에는 항상 error=null이어야 한다")
        void success_alwaysErrorNull() {
            ApiResponse<String> withData = ApiResponse.success("data");
            ApiResponse<Void> withoutData = ApiResponse.success();

            assertThat(withData.error()).isNull();
            assertThat(withoutData.error()).isNull();
        }

        @Test
        @DisplayName("error 응답에는 항상 data=null이어야 한다")
        void error_alwaysDataNull() {
            ApiResponse<String> response = ApiResponse.error("CODE", "msg");

            assertThat(response.data()).isNull();
        }
    }
}
