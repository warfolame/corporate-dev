package io.github.warfolame.moveorder.domain;

/**
 * The payment provider did not give an answer we can act on: a timeout, a refused connection,
 * HTTP 429 or a 5xx. "Try later": nothing was decided, so the order stays as it was.
 * Plain Java, no Spring and no HTTP type: the adapter in {@code client} translates into this.
 */
public class DownstreamUnavailable extends RuntimeException {

    public DownstreamUnavailable(String message) {
        super(message);
    }
}
