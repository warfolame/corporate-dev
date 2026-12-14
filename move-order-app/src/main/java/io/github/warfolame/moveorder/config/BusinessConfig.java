package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.domain.PriceCalculator;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The business settings as beans: the price calculator over the yaml tariff, and the clock that says
 * what "today" is. Both are plain Java; Spring only creates them.
 */
@Configuration
@EnableConfigurationProperties(PricingProperties.class)
public class BusinessConfig {

    @Bean
    public PriceCalculator priceCalculator(PricingProperties pricing) {
        return new PriceCalculator(pricing.tariff());
    }

    /**
     * A move date is a date in Almaty. On a server in UTC, 02:00 in Almaty is still "yesterday";
     * this clock keeps "today" right. Tests can replace the bean to stand on a fixed day.
     */
    @Bean
    public Clock clock(@Value("${app.time-zone}") ZoneId zone) {
        return Clock.system(zone);
    }
}
