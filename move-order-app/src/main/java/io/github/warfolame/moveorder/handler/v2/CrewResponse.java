package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.Crew;
import io.github.warfolame.moveorder.domain.CrewOnDay;
import java.util.UUID;

/**
 * A crew.
 *
 * @param maxRooms the biggest move it takes: two rooms per mover
 * @param free     free on the day asked with {@code ?freeOn=}; {@code null} when no day was asked
 */
public record CrewResponse(UUID id, String name, int size, String truck, boolean active, int maxRooms, Boolean free) {

    static CrewResponse from(CrewOnDay row) {
        return from(row.crew(), row.free());
    }

    static CrewResponse from(Crew crew, Boolean free) {
        return new CrewResponse(crew.id().value(), crew.name(), crew.size(), crew.truck(), crew.active(),
                crew.maxRooms(), free);
    }
}
