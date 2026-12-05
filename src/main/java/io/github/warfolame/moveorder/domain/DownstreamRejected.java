package io.github.warfolame.moveorder.domain;

/**
 * The payment provider answered and said no: a 4xx other than 429 (400, 401, 404, 409, ...).
 * "We sent a bad request": trying again with the same request will not help, so it is a different
 * type from {@link DownstreamUnavailable}. The order stays as it was.
 */
public class DownstreamRejected extends RuntimeException {

    public DownstreamRejected(String message) {
        super(message);
    }
}
