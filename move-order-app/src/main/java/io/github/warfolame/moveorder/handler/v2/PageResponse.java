package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.ResultPage;
import java.util.List;
import java.util.function.Function;

/**
 * A page of a list: the rows, and enough to draw "page 2 of 5".
 *
 * @param page 0-based
 */
public record PageResponse<T>(List<T> items, int page, int size, long total, int totalPages) {

    static <S, T> PageResponse<T> from(ResultPage<S> page, Function<S, T> row) {
        return new PageResponse<>(page.items().stream().map(row).toList(),
                page.page(), page.size(), page.total(), page.totalPages());
    }
}
