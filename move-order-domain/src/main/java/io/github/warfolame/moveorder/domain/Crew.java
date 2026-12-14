package io.github.warfolame.moveorder.domain;

import java.util.Objects;

/**
 * A moving crew: some movers and one truck. A crew does at most one move a day (the
 * {@code crew_booking_one_move_per_day} constraint), and takes at most two rooms per mover.
 *
 * @param id     surrogate key
 * @param name   unique, e.g. {@code Alatau}
 * @param size   movers, 2..8
 * @param truck  what they drive, e.g. {@code GAZelle Next, 4 m}
 * @param active an inactive crew keeps its history but gets no new moves
 */
public record Crew(CrewId id, String name, int size, String truck, boolean active) {

    /** Two rooms per mover: a crew of 2 takes up to 4 rooms. */
    public static final int ROOMS_PER_MOVER = 2;

    public Crew {
        Objects.requireNonNull(id, "id must not be null");
        if (name == null || name.isBlank() || name.strip().length() > 40) {
            throw new IllegalArgumentException("crew name must be 1..40 characters");
        }
        if (size < 2 || size > 8) {
            throw new IllegalArgumentException("crew size must be between 2 and 8");
        }
        if (truck == null || truck.isBlank() || truck.strip().length() > 60) {
            throw new IllegalArgumentException("truck must be 1..60 characters");
        }
        name = name.strip();
        truck = truck.strip();
    }

    public int maxRooms() {
        return size * ROOMS_PER_MOVER;
    }

    /**
     * May this crew take a move of this size?
     *
     * @throws CrewUnavailable if the crew is inactive or too small for the rooms
     */
    public void checkCanTake(int rooms) {
        if (!active) {
            throw new CrewUnavailable("crew " + name + " is not active");
        }
        if (rooms > maxRooms()) {
            throw new CrewUnavailable("crew " + name + " (" + size + " movers) takes at most " + maxRooms()
                    + " rooms, the move has " + rooms);
        }
    }

    public Crew withActive(boolean newActive) {
        return new Crew(id, name, size, truck, newActive);
    }
}
