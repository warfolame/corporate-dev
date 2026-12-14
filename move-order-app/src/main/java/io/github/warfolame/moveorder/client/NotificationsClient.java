package io.github.warfolame.moveorder.client;

import io.github.warfolame.moveorder.domain.CustomerNotifications;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.EventType;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import java.net.SocketTimeoutException;
import java.util.Objects;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * HTTP adapter of {@link CustomerNotifications}: {@code POST /notifications} on the SMS gateway with
 * {@code {"orderNumber": "MO-2026-0001", "event": "COMPLETED"}}. The answers are sorted exactly like
 * {@link PaymentsClient}'s; what the caller does with them is different (it logs, it does not fail).
 */
public final class NotificationsClient implements CustomerNotifications {

    public static final String NOTIFICATIONS = "/notifications";

    private final RestClient rest;

    public NotificationsClient(RestClient rest) {
        this.rest = Objects.requireNonNull(rest, "rest must not be null");
    }

    @Override
    public void notify(MoveOrderNumber number, EventType type) {
        HttpStatusCode status;
        try {
            status = rest.post()
                    .uri(NOTIFICATIONS)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new Notification(number.value(), type.name()))
                    .retrieve()
                    .toBodilessEntity()
                    .getStatusCode();
        } catch (ResourceAccessException e) {
            throw new DownstreamUnavailable(e.getMostSpecificCause() instanceof SocketTimeoutException
                    ? "downstream timeout" : "downstream unreachable");
        } catch (RestClientResponseException e) {
            throw PaymentsClient.map(e.getStatusCode().value());
        }
        if (!status.is2xxSuccessful()) {
            throw PaymentsClient.map(status.value());
        }
    }

    /** The body: the number and what happened. No name, no phone, no address. */
    public record Notification(String orderNumber, String event) {
    }
}
