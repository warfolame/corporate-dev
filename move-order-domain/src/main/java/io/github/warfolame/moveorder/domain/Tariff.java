package io.github.warfolame.moveorder.domain;

/**
 * The price list, in whole tenge (KZT). The numbers come from {@code app.pricing} in yaml; the
 * arithmetic is {@link PriceCalculator}. Nothing here knows Spring.
 *
 * @param baseKzt                   the call-out: truck, crew to the door, packing material
 * @param perRoomKzt                for each room
 * @param includedKm                kilometres in the base price
 * @param perKmKzt                  for each kilometre after those
 * @param stairsPerFloorPerRoomKzt  no elevator: per floor above the first, per room
 * @param depositPercent            share of the total paid before a crew is booked, 0..100
 */
public record Tariff(
        long baseKzt,
        long perRoomKzt,
        int includedKm,
        long perKmKzt,
        long stairsPerFloorPerRoomKzt,
        int depositPercent) {

    public Tariff {
        if (baseKzt < 0 || perRoomKzt < 0 || includedKm < 0 || perKmKzt < 0 || stairsPerFloorPerRoomKzt < 0) {
            throw new IllegalArgumentException("tariff amounts must not be negative");
        }
        if (depositPercent < 0 || depositPercent > 100) {
            throw new IllegalArgumentException("depositPercent must be between 0 and 100, was " + depositPercent);
        }
    }
}
