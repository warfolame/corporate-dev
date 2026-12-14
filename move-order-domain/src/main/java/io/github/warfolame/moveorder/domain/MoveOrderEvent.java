package io.github.warfolame.moveorder.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * One line of an order's history: what happened, the status after it, who did it and in which
 * request. Written in the same transaction as the change, so a change without its line cannot exist.
 *
 * @param orderId       the order
 * @param type          what happened
 * @param status        the order's status after it
 * @param actor         the token's {@code sub}; never a name from the request body
 * @param note          a short fact for people ("crew Alatau", "deposit 13100 KZT"); no personal data
 * @param correlationId the request's id, the same as in the log line
 * @param at            when, set by the database for a new row
 */
public record MoveOrderEvent(
        MoveOrderId orderId,
        EventType type,
        MoveOrderStatus status,
        String actor,
        String note,
        String correlationId,
        Instant at) {

    public MoveOrderEvent {
        Objects.requireNonNull(orderId, "orderId must not be null");
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(actor, "actor must not be null");
    }

    /** A new line; the database fills {@code at}. */
    public static MoveOrderEvent of(MoveOrder order, EventType type, String actor, String note, String correlationId) {
        return new MoveOrderEvent(order.id(), type, order.status(), actor, note, correlationId, null);
    }
}
