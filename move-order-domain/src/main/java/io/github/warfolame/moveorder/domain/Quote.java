package io.github.warfolame.moveorder.domain;

import java.util.List;

/**
 * The price of a move, line by line, and the deposit that must be paid before a crew is booked.
 *
 * @param lines      what makes up the total, in order
 * @param totalKzt   the sum of the lines
 * @param depositKzt {@code depositPercent} of the total, rounded up to 100 KZT
 */
public record Quote(List<QuoteLine> lines, long totalKzt, long depositKzt) {

    public Quote {
        lines = List.copyOf(lines);
        long sum = lines.stream().mapToLong(QuoteLine::amountKzt).sum();
        if (sum != totalKzt) {
            throw new IllegalArgumentException("total " + totalKzt + " is not the sum of the lines " + sum);
        }
    }
}
