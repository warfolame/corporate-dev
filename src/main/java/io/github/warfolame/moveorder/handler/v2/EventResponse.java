package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.MoveOrderEvent;
import java.time.Instant;

/**
 * One line of an order's history.
 *
 * @param correlationId the request that did it: search the log for {@code correlationId=<this>}
 */
public record EventResponse(String type, String status, String actor, String note, String correlationId, Instant at) {

    static EventResponse from(MoveOrderEvent event) {
        return new EventResponse(event.type().name(), event.status().name(), event.actor(), event.note(),
                event.correlationId(), event.at());
    }
}
