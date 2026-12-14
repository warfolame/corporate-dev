package io.github.warfolame.moveorder.domain;

import java.time.LocalDate;

/**
 * The crew already has a move that day. Thrown when the {@code UNIQUE (crew_id, move_date)}
 * constraint refuses the booking, so two dispatchers racing for the same slot end with one booking
 * and one 409 {@code CREW_BUSY}. Unchecked: the scheduling transaction rolls back with it.
 */
public class CrewBusy extends RuntimeException {

    public CrewBusy(String crewName, LocalDate date, Throwable cause) {
        super("crew " + crewName + " already has a move on " + date, cause);
    }
}
