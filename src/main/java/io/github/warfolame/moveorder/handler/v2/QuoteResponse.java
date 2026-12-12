package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.Quote;
import java.util.List;

/**
 * A price, line by line, in whole tenge.
 *
 * @param depositKzt what must be paid before a crew is booked
 */
public record QuoteResponse(List<Line> lines, long totalKzt, long depositKzt) {

    public record Line(String label, long amountKzt) {
    }

    static QuoteResponse from(Quote quote) {
        return new QuoteResponse(
                quote.lines().stream().map(line -> new Line(line.label(), line.amountKzt())).toList(),
                quote.totalKzt(),
                quote.depositKzt());
    }
}
