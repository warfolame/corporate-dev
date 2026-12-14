package io.github.warfolame.moveorder.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Everything staff see about one order: the order itself (Labs 1-6), what the move is and costs,
 * who moves it and when. A read model: built from one SELECT, never written back as a whole.
 *
 * @param order        status, number, title, deposit flag
 * @param details      the move; {@code null} for an order made through API v1
 * @param priceKzt     the quoted total; {@code null} without details
 * @param depositKzt   the deposit to take; {@code null} without details
 * @param booking      the crew and day; {@code null} until it is scheduled, and again after a cancel
 * @param cancelReason why it was cancelled; {@code null} otherwise
 * @param createdAt    when it was registered
 * @param updatedAt    when it last changed
 */
public record MoveOrderCard(
        MoveOrder order,
        MoveDetails details,
        Long priceKzt,
        Long depositKzt,
        Booking booking,
        String cancelReason,
        Instant createdAt,
        Instant updatedAt) {

    public MoveOrderCard {
        Objects.requireNonNull(order, "order must not be null");
    }

    public MoveOrderCard withOrder(MoveOrder changed) {
        return new MoveOrderCard(changed, details, priceKzt, depositKzt, booking, cancelReason, createdAt, updatedAt);
    }
}
