package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.MoveDetails;
import io.github.warfolame.moveorder.domain.MoveOrderCard;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One row of the orders list. The phone is masked here ({@code +7 7** *** **01}): a list is seen by
 * whoever stands behind the screen; the full number is on the card of one order.
 */
public record OrderSummaryResponse(
        UUID id,
        String businessKey,
        String status,
        String title,
        String customerName,
        String customerPhone,
        Integer rooms,
        Long priceKzt,
        boolean depositPaid,
        String crewName,
        LocalDate moveDate,
        Instant createdAt) {

    static OrderSummaryResponse from(MoveOrderCard card) {
        MoveDetails d = card.details();
        return new OrderSummaryResponse(
                card.order().id().value(),
                card.order().number().value(),
                card.order().status().name(),
                card.order().title(),
                d == null ? null : d.customerName(),
                d == null ? null : d.maskedPhone(),
                d == null ? null : d.rooms(),
                card.priceKzt(),
                card.order().depositPaid(),
                card.booking() == null ? null : card.booking().crewName(),
                card.booking() == null ? null : card.booking().moveDate(),
                card.createdAt());
    }
}
