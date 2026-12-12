package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.domain.CustomerNotifications;
import io.github.warfolame.moveorder.domain.MoveOrderChanged;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The side effect. {@link MoveOrderService} publishes {@link MoveOrderChanged} inside its transaction;
 * this runs only <b>after the commit</b>, in the same request thread (so the correlation id is still in
 * the MDC and goes out on the call). By then the order has changed for good:
 * <ul>
 *   <li>the gateway answers 2xx: one INFO line, {@code notifications{outcome=sent}} + 1;</li>
 *   <li>timeout, 429, 5xx, 4xx or anything else: one WARN line, {@code notifications{outcome=failed}} + 1,
 *       and the user still gets the success status. No retry, no second message.</li>
 * </ul>
 * A rolled-back change (e.g. a 503 from the payment provider) never reaches this method.
 */
@Component
public class CustomerNotifier {

    private static final Logger log = LoggerFactory.getLogger(CustomerNotifier.class);

    private final CustomerNotifications notifications;
    private final MeterRegistry meters;

    public CustomerNotifier(CustomerNotifications notifications, MeterRegistry meters) {
        this.notifications = notifications;
        this.meters = meters;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(MoveOrderChanged change) {
        try {
            notifications.notify(change.number(), change.type());
            meters.counter("notifications", "outcome", "sent").increment();
            log.info("customer notified: move order {} {}", change.number().value(), change.type());
        } catch (RuntimeException e) {
            meters.counter("notifications", "outcome", "failed").increment();
            log.warn("customer NOT notified: move order {} {}, {} (side effect: the change stays)",
                    change.number().value(), change.type(), e.getMessage());
        }
    }
}
