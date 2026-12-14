package io.github.warfolame.moveorder.domain;

/**
 * The request is well-formed JSON but asks for something that cannot be, e.g. a move date in the
 * past. 400 {@code VALIDATION}. Only this type becomes a 400: a plain {@link IllegalArgumentException}
 * from deep inside is a bug and stays a 500.
 */
public class InvalidInput extends IllegalArgumentException {

    public InvalidInput(String message) {
        super(message);
    }
}
