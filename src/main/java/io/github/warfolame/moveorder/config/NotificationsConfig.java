package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.client.NotificationsClient;
import io.github.warfolame.moveorder.domain.CustomerNotifications;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Wires the second outbound port, the SMS gateway, the same way as {@link PaymentsConfig}. */
@Configuration
@EnableConfigurationProperties(NotificationsProperties.class)
public class NotificationsConfig {

    @Bean
    public CustomerNotifications customerNotifications(RestClient.Builder builder, NotificationsProperties props) {
        return new NotificationsClient(PaymentsConfig.downstream(builder.clone(), props.baseUrl(), props.timeout()));
    }
}
