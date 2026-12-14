package io.github.warfolame.moveorder.handler.v2;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

/** {@code POST /api/v2/move-orders/{id}/schedule}: which crew, which day (Almaty date). */
public record ScheduleRequest(
        @NotNull @Schema(example = "c4e00001-2026-4000-8000-000000000001") UUID crewId,
        @NotNull @Schema(example = "2026-12-20") LocalDate moveDate) {
}
