package io.github.warfolame.moveorder.domain;

/**
 * The crew cannot take this move at all: it is inactive, or too small for the rooms.
 * The HTTP edge answers 409 {@code CREW_UNAVAILABLE}; the order does not change.
 */
public class CrewUnavailable extends RuntimeException {

    public CrewUnavailable(String message) {
        super(message);
    }
}
