package io.github.warfolame.moveorder.domain;

import java.util.UUID;

/**
 * Surrogate identifier of a crew. The name people use is {@link Crew#name()}.
 *
 * @param value the UUID; must not be null
 */
public record CrewId(UUID value) {

    public CrewId {
        if (value == null) {
            throw new IllegalArgumentException("CrewId must not be null");
        }
    }

    public static CrewId newId() {
        return new CrewId(UUID.randomUUID());
    }
}
