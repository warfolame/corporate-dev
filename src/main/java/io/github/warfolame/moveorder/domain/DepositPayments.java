package io.github.warfolame.moveorder.domain;

/**
 * Outbound port to the payment provider that holds the customer's deposit.
 * The domain owns this interface; the HTTP adapter lives in {@code client}.
 */
public interface DepositPayments {

    /**
     * Lab 3. No endpoint asks this: there is no schedule call over HTTP.
     *
     * @return {@code true} if the provider has received the deposit for this order
     * @throws RuntimeException of any kind if the provider cannot answer (timeout, 5xx)
     */
    boolean isDepositPaid(MoveOrderNumber number);

    /**
     * Lab 6, the one call to another system. The move is done: the provider settles the order
     * (takes the held deposit and bills the rest). It is required for {@code IN_PROGRESS -> COMPLETED}:
     * the caller writes COMPLETED only after this returns. Attempted once, never retried here.
     *
     * @throws DownstreamUnavailable timeout, refused connection, 429 or 5xx: try later, nothing settled
     * @throws DownstreamRejected    any other 4xx: the provider refuses this order
     */
    void settle(MoveOrderNumber number);
}
