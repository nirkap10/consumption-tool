package com.nirkap.consumption.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// The example is what Swagger shows as the request body.
@Schema(example = """
        {"id": "acme-1", "name": "Acme"}""")
public record CreateOrganizationRequest(
        @NotBlank @Size(max = 255) String id,
        @NotBlank String name) {
}
