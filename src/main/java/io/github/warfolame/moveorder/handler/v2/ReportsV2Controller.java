package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.config.ReportService;
import io.github.warfolame.moveorder.handler.ErrorBody;
import io.github.warfolame.moveorder.handler.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Money and the week ahead. MANAGER only, on the URL and on the service. */
@RestController
@RequestMapping("/api/v2/reports")
@Tag(name = "v2 · Reports")
@SecurityRequirement(name = OpenApiConfig.BEARER)
public class ReportsV2Controller {

    private final ReportService reports;

    public ReportsV2Controller(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/summary")
    @Operation(summary = "Orders per status, revenue, open pipeline, deposits owed, moves of the next 7 days. MANAGER only")
    @ApiResponse(responseCode = "200", description = "The report")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: a DISPATCHER", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public ReportResponse summary() {
        return ReportResponse.from(reports.summary());
    }
}
