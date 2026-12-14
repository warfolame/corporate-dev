package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.domain.Tariff;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The price list from {@code app.pricing} in {@code application.yaml}: whole tenge. A change of
 * tariff is a yaml change and a restart, not a code change. Bad numbers stop the start: the
 * {@link Tariff} constructor checks them.
 */
@ConfigurationProperties(prefix = "app.pricing")
public record PricingProperties(
        long baseKzt,
        long perRoomKzt,
        int includedKm,
        long perKmKzt,
        long stairsPerFloorPerRoomKzt,
        int depositPercent) {

    public Tariff tariff() {
        return new Tariff(baseKzt, perRoomKzt, includedKm, perKmKzt, stairsPerFloorPerRoomKzt, depositPercent);
    }
}
