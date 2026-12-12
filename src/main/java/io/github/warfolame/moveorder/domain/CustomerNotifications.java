package io.github.warfolame.moveorder.domain;

/**
 * Outbound port to the SMS gateway that tells the customer about their move. The other column of
 * the Lab 6 table: a <b>side effect</b>. The order has already changed when this is called; a failure
 * here is logged and counted, and the answer to the user stays a success.
 *
 * <p>Only the order number and what happened leave the system: no name, no phone, no address. The
 * gateway looks the customer up on its side.
 */
public interface CustomerNotifications {

    /**
     * Attempted once, never retried.
     *
     * @throws DownstreamUnavailable timeout, refused connection, 429 or 5xx
     * @throws DownstreamRejected    any other 4xx
     */
    void notify(MoveOrderNumber number, EventType type);
}
