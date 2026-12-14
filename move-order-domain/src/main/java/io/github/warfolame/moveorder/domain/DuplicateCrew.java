package io.github.warfolame.moveorder.domain;

/** A crew with this name already exists ({@code crew.name} is UNIQUE). 409 {@code DUPLICATE}. */
public class DuplicateCrew extends RuntimeException {

    public DuplicateCrew(String name, Throwable cause) {
        super("duplicate crew: " + name, cause);
    }
}
