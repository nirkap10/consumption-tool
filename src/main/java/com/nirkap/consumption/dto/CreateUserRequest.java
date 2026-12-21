package com.nirkap.consumption.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

// The example is what Swagger shows as the request body.
@Schema(example = """
        {"organizationId": "acme-1", "monthlyAllowance": 1000}""")
public record CreateUserRequest(
        @NotBlank String organizationId,
        @NotNull @PositiveOrZero Long monthlyAllowance) {
}
