package io.github.warfolame.moveorder.domain;

/** No staff member has this username. 404. */
public class StaffNotFound extends RuntimeException {

    public StaffNotFound(String username) {
        super("staff member not found: " + username);
    }
}
