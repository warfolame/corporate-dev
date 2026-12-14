package io.github.warfolame.moveorder.handler.v2;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** {@code POST /api/v2/quotes}: the size of the move, nothing about the customer. */
public record QuoteRequest(
        @NotNull @Min(1) @Max(10) @Schema(example = "3") Integer rooms,
        @NotNull @Min(0) @Max(2000) @Schema(example = "6") Integer distanceKm,
        @NotNull @Min(1) @Max(40) @Schema(example = "4") Integer floor,
        @NotNull @Schema(example = "false") Boolean elevator) {
}
