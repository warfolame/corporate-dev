package io.github.warfolame.moveorder.domain;

/** What can happen to a move order. Each one is a row in its history ({@link MoveOrderEvent}). */
public enum EventType {
    CREATED,
    DEPOSIT_PAID,
    SCHEDULED,
    STARTED,
    COMPLETED,
    CANCELLED
}
