package io.github.warfolame.moveorder.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Prices a move from its size, distance and stairs. Pure arithmetic over a {@link Tariff}: the same
 * input always gives the same quote, so the quote shown before an order is created is the price
 * stored with it.
 *
 * <pre>
 * base
 * + rooms x per room
 * + (km - included km) x per km             when the distance is longer than the included km
 * + (floor - 1) x rooms x stairs            when there is no elevator and the floor is above the first
 * deposit = total x deposit % , rounded up to 100 KZT
 * </pre>
 */
public final class PriceCalculator {

    private final Tariff tariff;

    public PriceCalculator(Tariff tariff) {
        this.tariff = Objects.requireNonNull(tariff, "tariff must not be null");
    }

    public Quote quote(MoveDetails move) {
        return quote(move.rooms(), move.distanceKm(), move.floor(), move.elevator());
    }

    /** The same checks as {@link MoveDetails}: rooms 1..10, distance 0..2000, floor 1..40. */
    public Quote quote(int rooms, int distanceKm, int floor, boolean elevator) {
        if (rooms < 1 || rooms > 10 || distanceKm < 0 || distanceKm > 2000 || floor < 1 || floor > 40) {
            throw new IllegalArgumentException("rooms 1..10, distanceKm 0..2000 and floor 1..40");
        }
        List<QuoteLine> lines = new ArrayList<>();
        lines.add(new QuoteLine("Call-out: truck, crew, packing", tariff.baseKzt()));
        lines.add(new QuoteLine("Rooms: " + rooms + " x " + tariff.perRoomKzt(), rooms * tariff.perRoomKzt()));

        int extraKm = distanceKm - tariff.includedKm();
        if (extraKm > 0) {
            lines.add(new QuoteLine("Distance: " + extraKm + " km after " + tariff.includedKm() + " x " + tariff.perKmKzt(),
                    extraKm * tariff.perKmKzt()));
        }
        if (!elevator && floor > 1) {
            int floors = floor - 1;
            lines.add(new QuoteLine("Stairs, no elevator: " + floors + " floors x " + rooms + " rooms x "
                    + tariff.stairsPerFloorPerRoomKzt(), (long) floors * rooms * tariff.stairsPerFloorPerRoomKzt()));
        }

        long total = lines.stream().mapToLong(QuoteLine::amountKzt).sum();
        return new Quote(lines, total, deposit(total));
    }

    /** {@code depositPercent} of the total, rounded up to the next 100 KZT: 13080 becomes 13100. */
    long deposit(long total) {
        long raw = total * tariff.depositPercent();
        long exact = raw / 100 + (raw % 100 == 0 ? 0 : 1);
        return (exact + 99) / 100 * 100;
    }
}
