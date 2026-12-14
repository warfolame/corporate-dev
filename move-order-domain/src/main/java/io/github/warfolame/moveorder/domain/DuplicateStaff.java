package io.github.warfolame.moveorder.domain;

/** Somebody already logs in with this username. 409 {@code DUPLICATE}; the first user stays. */
public class DuplicateStaff extends RuntimeException {

    public DuplicateStaff(String username, Throwable cause) {
        super("duplicate username: " + username, cause);
    }
}
