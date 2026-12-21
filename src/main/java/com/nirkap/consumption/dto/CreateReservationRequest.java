package com.nirkap.consumption.dto;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// The example is what Swagger shows as the request body.
@Schema(example = """
        {"eventId": "usage-2", "userId": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "serviceName": "chat", "tokens": 100}""")
public record CreateReservationRequest(
        @NotBlank @Size(max = 255) String eventId,
        @NotNull UUID userId,
        @NotBlank @Size(max = 255) String serviceName,
        @NotNull @Positive Long tokens) {
}
