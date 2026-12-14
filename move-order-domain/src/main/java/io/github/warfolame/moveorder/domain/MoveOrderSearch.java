package io.github.warfolame.moveorder.domain;

/**
 * Which orders a list shows, and which page of them.
 *
 * @param status only this status; {@code null} for all
 * @param text   part of the number, the title or the customer's name, case ignored; {@code null} for any
 * @param page   0-based
 * @param size   1..100 rows
 */
public record MoveOrderSearch(MoveOrderStatus status, String text, int page, int size) {

    public static final int MAX_SIZE = 100;

    public MoveOrderSearch {
        if (page < 0) {
            throw new IllegalArgumentException("page must not be negative");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_SIZE);
        }
        text = text == null || text.isBlank() ? null : text.strip();
    }
}
