package io.github.warfolame.moveorder.domain;

/**
 * Lifecycle of a move order: REQUESTED -> SCHEDULED -> IN_PROGRESS -> COMPLETED,
 * and CANCELLED from REQUESTED or SCHEDULED.
 */
public enum MoveOrderStatus {

    /** Customer asked for a move; no crew or date yet. */
    REQUESTED,

    /** Crew and date are assigned. */
    SCHEDULED,

    /** Crew arrived and the move has started. */
    IN_PROGRESS,

    /** Move is finished and paid; the order is closed. */
    COMPLETED,

    /**
     * The customer called it off before the crew started (from REQUESTED or SCHEDULED). Closed:
     * the crew's day is free again, and nothing goes back. A started move cannot be cancelled.
     */
    CANCELLED;

    /** COMPLETED and CANCELLED: nothing moves out of them. */
    public boolean isClosed() {
        return this == COMPLETED || this == CANCELLED;
    }
}
