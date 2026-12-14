package io.github.warfolame.moveorder.config;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the SMS gateway lives and how long we wait for it, from {@code app.notifications.*}.
 * Shorter than the payment timeout: nothing waits for this answer but the user's spinner.
 *
 * @param baseUrl dev: the demo provider on 9090; prod: {@code APP_NOTIFICATIONS_BASEURL}, else the provider ({@code APP_DOWNSTREAM_BASEURL})
 * @param timeout connect and read timeout, e.g. {@code 1s}
 */
@ConfigurationProperties(prefix = "app.notifications")
public record NotificationsProperties(URI baseUrl, Duration timeout) {

    public NotificationsProperties {
        Objects.requireNonNull(baseUrl, "app.notifications.base-url must be set");
        Objects.requireNonNull(timeout, "app.notifications.timeout must be set");
    }
}
