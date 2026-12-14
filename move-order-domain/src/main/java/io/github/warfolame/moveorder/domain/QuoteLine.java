package io.github.warfolame.moveorder.domain;

/**
 * One line of a {@link Quote}, as the customer sees it: {@code Rooms: 3 x 15000 KZT  45000}.
 *
 * @param label     what the line is for
 * @param amountKzt how much, in whole tenge
 */
public record QuoteLine(String label, long amountKzt) {
}
