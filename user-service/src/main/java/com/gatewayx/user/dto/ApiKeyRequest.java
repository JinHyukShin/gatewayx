package com.gatewayx.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ApiKeyRequest(
        @NotBlank String name,
        String description,
        @NotBlank @Pattern(regexp = "FREE|STANDARD|PREMIUM") String rateLimitTier
) {
}
