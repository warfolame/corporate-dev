package io.github.warfolame.moveorder.domain;

import java.util.List;
import java.util.Map;

/**
 * The manager's one-screen view of the business.
 *
 * @param byStatus           how many orders are in each status (every status present, 0 if none)
 * @param completedRevenueKzt the quoted prices of COMPLETED orders, summed
 * @param pipelineKzt        the quoted prices of orders still open (REQUESTED, SCHEDULED, IN_PROGRESS)
 * @param depositsAwaiting   REQUESTED orders whose deposit is not paid yet
 * @param depositsAwaitingKzt the deposits those orders still owe
 * @param upcoming           the booked moves from today on, for the next days, earliest first
 */
public record ReportSummary(
        Map<MoveOrderStatus, Long> byStatus,
        long completedRevenueKzt,
        long pipelineKzt,
        long depositsAwaiting,
        long depositsAwaitingKzt,
        List<UpcomingMove> upcoming) {

    public ReportSummary {
        byStatus = Map.copyOf(byStatus);
        upcoming = List.copyOf(upcoming);
    }
}
