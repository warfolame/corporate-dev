package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.domain.ReportSummary;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The manager's report. Money in whole tenge. No customer names or phones. */
public record ReportResponse(
        Map<String, Long> byStatus,
        long completedRevenueKzt,
        long pipelineKzt,
        long depositsAwaiting,
        long depositsAwaitingKzt,
        List<Upcoming> upcoming) {

    public record Upcoming(LocalDate date, String crewName, String orderNumber, String status, Integer rooms) {
    }

    static ReportResponse from(ReportSummary summary) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (MoveOrderStatus status : MoveOrderStatus.values()) {
            byStatus.put(status.name(), summary.byStatus().getOrDefault(status, 0L));
        }
        return new ReportResponse(byStatus, summary.completedRevenueKzt(), summary.pipelineKzt(),
                summary.depositsAwaiting(), summary.depositsAwaitingKzt(),
                summary.upcoming().stream().map(m -> new Upcoming(m.date(), m.crewName(), m.orderNumber(),
                        m.status().name(), m.rooms())).toList());
    }
}
