package com.nirkap.consumption.dto;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// The example is what Swagger shows as the request body.
@Schema(example = """
        {"eventId": "grant-1", "userId": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "amount": 500, "reason": "extra budget"}""")
public record CreateGrantRequest(
        @NotBlank @Size(max = 255) String eventId,
        @NotNull UUID userId,
        @NotNull @Positive Long amount,
        @Size(max = 255) String reason) {
}
