package io.github.warfolame.moveorder.domain;

/** No crew has this id. The HTTP edge answers 404. */
public class CrewNotFound extends RuntimeException {

    public CrewNotFound(CrewId id) {
        super("crew not found: " + id.value());
    }
}
