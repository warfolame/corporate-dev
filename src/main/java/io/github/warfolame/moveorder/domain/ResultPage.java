package io.github.warfolame.moveorder.domain;

import java.util.List;

/**
 * One page of a longer list.
 *
 * @param items the rows on this page
 * @param page  0-based page number
 * @param size  the page size asked for
 * @param total how many rows match in all
 */
public record ResultPage<T>(List<T> items, int page, int size, long total) {

    public ResultPage {
        items = List.copyOf(items);
    }

    public int totalPages() {
        return (int) ((total + size - 1) / size);
    }
}
