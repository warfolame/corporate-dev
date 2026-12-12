package io.github.warfolame.moveorder.handler.v2;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code POST /api/v2/crews}, manager only. */
public record CreateCrewRequest(
        @NotBlank @Size(max = 40) @Schema(example = "Shymbulak") String name,
        @NotNull @Min(2) @Max(8) @Schema(example = "3") Integer size,
        @NotBlank @Size(max = 60) @Schema(example = "Hyundai Porter, 3 m") String truck) {
}
