package io.github.warfolame.moveorder.handler.v2;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code POST /api/v2/move-orders/{id}/cancel}: a cancel always says why. */
public record CancelRequest(
        @NotBlank @Size(max = 200) @Schema(example = "customer moved the date to spring") String reason) {
}
