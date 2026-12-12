package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.MoveDetails;
import io.github.warfolame.moveorder.domain.MoveOrderCard;
import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One order in API v2: grouped, not flat. {@code customer}, {@code move}, {@code price} are
 * {@code null} for an order made through API v1; {@code booking} is {@code null} until it is scheduled.
 *
 * @param actions what the caller may do next with this order, for this caller's role:
 *                {@code DEPOSIT}, {@code SCHEDULE}, {@code START}, {@code COMPLETE}, {@code CANCEL}.
 *                The server still checks every action; this list only spares the page a useless button.
 */
public record OrderCardResponse(
        UUID id,
        @Schema(example = "MO-2026-0042") String businessKey,
        @Schema(example = "REQUESTED") String status,
        String title,
        boolean depositPaid,
        Customer customer,
        Move move,
        Price price,
        Booking booking,
        String cancelReason,
        Instant createdAt,
        Instant updatedAt,
        List<String> actions) {

    public record Customer(String name, String phone) {
    }

    public record Move(String from, String to, int rooms, int distanceKm, int floor, boolean elevator) {
    }

    public record Price(long totalKzt, long depositKzt) {
    }

    public record Booking(UUID crewId, String crewName, LocalDate moveDate) {
    }

    static OrderCardResponse from(MoveOrderCard card, boolean manager) {
        MoveDetails d = card.details();
        return new OrderCardResponse(
                card.order().id().value(),
                card.order().number().value(),
                card.order().status().name(),
                card.order().title(),
                card.order().depositPaid(),
                d == null ? null : new Customer(d.customerName(), d.customerPhone()),
                d == null ? null : new Move(d.fromAddress(), d.toAddress(), d.rooms(), d.distanceKm(), d.floor(), d.elevator()),
                card.priceKzt() == null ? null : new Price(card.priceKzt(), card.depositKzt() == null ? 0 : card.depositKzt()),
                card.booking() == null ? null
                        : new Booking(card.booking().crewId().value(), card.booking().crewName(), card.booking().moveDate()),
                card.cancelReason(),
                card.createdAt(),
                card.updatedAt(),
                actions(card, manager));
    }

    /** The status table and the deposit rule, read for buttons. The service is still the judge. */
    static List<String> actions(MoveOrderCard card, boolean manager) {
        List<String> actions = new ArrayList<>();
        MoveOrderStatus status = card.order().status();
        switch (status) {
            case REQUESTED -> {
                actions.add(card.order().depositPaid() ? "SCHEDULE" : "DEPOSIT");
                actions.add("CANCEL");
            }
            case SCHEDULED -> {
                actions.add("START");
                actions.add("CANCEL");
            }
            case IN_PROGRESS -> {
                if (manager) {
                    actions.add("COMPLETE");
                }
            }
            case COMPLETED, CANCELLED -> {
            }
        }
        return actions;
    }
}
