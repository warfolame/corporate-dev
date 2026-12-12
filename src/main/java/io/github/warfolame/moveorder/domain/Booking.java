package io.github.warfolame.moveorder.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Which crew does a move, and on which day (an Almaty date). One per order.
 *
 * @param crewId   the crew
 * @param crewName the crew's name, for people
 * @param moveDate the day of the move
 */
public record Booking(CrewId crewId, String crewName, LocalDate moveDate) {

    public Booking {
        Objects.requireNonNull(crewId, "crewId must not be null");
        Objects.requireNonNull(moveDate, "moveDate must not be null");
    }
}
