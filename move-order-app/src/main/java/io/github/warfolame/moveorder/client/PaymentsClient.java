package io.github.warfolame.moveorder.client;

import io.github.warfolame.moveorder.domain.DepositPayments;
import io.github.warfolame.moveorder.domain.DownstreamRejected;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import java.net.SocketTimeoutException;
import java.util.Objects;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Adapter for the {@link DepositPayments} port: the payment provider over HTTP.
 * The {@link RestClient} it gets already carries the base URL, the connect and read timeout
 * (both {@code app.downstream.timeout}) and the {@code X-Correlation-Id} header
 * ({@code PaymentsConfig.downstream}). This class opens the socket and translates every
 * failure into a domain exception, so the service never sees a Spring HTTP type.
 *
 * <p>The POST is sent once. There is no loop and no retry: a settlement is not safe to repeat
 * blindly, and the caller decides what a failure means for the order.
 */
public final class PaymentsClient implements DepositPayments {

    /** The path on the provider, relative to {@code app.downstream.base-url}. */
    public static final String SETTLEMENTS = "/settlements";

    private final RestClient rest;

    public PaymentsClient(RestClient rest) {
        this.rest = Objects.requireNonNull(rest, "rest must not be null");
    }

    /**
     * Not wired: no endpoint schedules an order, so nothing reads the deposit over HTTP. The only
     * call to the provider is {@link #settle}. ({@code DepositConfirmation} would turn this into
     * {@code PaymentsUnavailable}.)
     */
    @Override
    public boolean isDepositPaid(MoveOrderNumber number) {
        throw new UnsupportedOperationException("no deposit read in this product; the only call is settle");
    }

    /**
     * {@code POST /settlements} with {@code {"orderNumber": "MO-2026-0042"}}. Any 2xx in time is done.
     *
     * @throws DownstreamUnavailable timeout or no connection (no status at all), 429, 5xx
     * @throws DownstreamRejected    any other answer that is not 2xx
     */
    @Override
    public void settle(MoveOrderNumber number) {
        HttpStatusCode status;
        try {
            status = rest.post()
                    .uri(SETTLEMENTS)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new SettlementRequest(number.value()))
                    .retrieve()
                    .toBodilessEntity()
                    .getStatusCode();
        } catch (ResourceAccessException e) {
            // no HTTP status: the read or connect timeout ran out, or nobody listens on the port
            throw new DownstreamUnavailable(e.getMostSpecificCause() instanceof SocketTimeoutException
                    ? "downstream timeout"
                    : "downstream unreachable");
        } catch (RestClientResponseException e) {
            // toBodilessEntity() throws this for every 4xx and 5xx
            throw map(e.getStatusCode().value());
        }
        if (!status.is2xxSuccessful()) {
            throw map(status.value());
        }
    }

    /** 429 and 5xx: "try later". Everything else that is not 2xx: "they refused our request". */
    static RuntimeException map(int status) {
        if (status == 429 || status >= 500) {
            return new DownstreamUnavailable("downstream " + status);
        }
        return new DownstreamRejected("downstream " + status);
    }

    /** The JSON body of the POST: the business key only. No title, no name, no amount. */
    public record SettlementRequest(String orderNumber) {
    }
}
