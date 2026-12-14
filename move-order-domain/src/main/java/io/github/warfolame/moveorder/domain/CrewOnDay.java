package io.github.warfolame.moveorder.domain;

import java.util.Objects;

/**
 * A crew, and whether it is free on the day the dispatcher is looking at.
 *
 * @param crew the crew
 * @param free {@code true} or {@code false} for the day asked; {@code null} when no day was asked
 */
public record CrewOnDay(Crew crew, Boolean free) {

    public CrewOnDay {
        Objects.requireNonNull(crew, "crew must not be null");
    }
}
