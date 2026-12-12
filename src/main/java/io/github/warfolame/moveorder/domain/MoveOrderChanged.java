package io.github.warfolame.moveorder.domain;

import java.util.Objects;

/**
 * Something the customer should hear about happened to an order: it was scheduled, completed or
 * cancelled. The service publishes it inside its transaction; the listener acts on it only after
 * the commit, so a rolled-back change never sends a message.
 *
 * @param number the order number the customer knows
 * @param type   what happened
 */
public record MoveOrderChanged(MoveOrderNumber number, EventType type) {

    public MoveOrderChanged {
        Objects.requireNonNull(number, "number must not be null");
        Objects.requireNonNull(type, "type must not be null");
    }
}
