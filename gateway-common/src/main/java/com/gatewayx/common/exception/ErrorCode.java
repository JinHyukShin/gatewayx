package com.gatewayx.common.exception;

public enum ErrorCode {

    INVALID_INPUT(400, "INVALID_INPUT", "Invalid input"),
    UNAUTHORIZED(401, "UNAUTHORIZED", "Unauthorized"),
    FORBIDDEN(403, "FORBIDDEN", "Access denied"),
    NOT_FOUND(404, "NOT_FOUND", "Resource not found"),
    DUPLICATE(409, "DUPLICATE", "Resource already exists"),
    INTERNAL_ERROR(500, "INTERNAL_ERROR", "Internal server error");

    private final int httpStatus;
    private final String code;
    private final String message;

    ErrorCode(int httpStatus, String code, String message) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
