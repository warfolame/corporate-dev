package io.github.warfolame.moveorder.domain;

import java.time.LocalDate;

/**
 * A booked move in the days ahead, for the manager's report. No customer data.
 *
 * @param date        the move day
 * @param crewName    who moves it
 * @param orderNumber the order
 * @param status      SCHEDULED or IN_PROGRESS
 * @param rooms       its size, {@code null} for a v1 order
 */
public record UpcomingMove(LocalDate date, String crewName, String orderNumber, MoveOrderStatus status, Integer rooms) {
}
