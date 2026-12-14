package io.github.warfolame.moveorder.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.github.warfolame.moveorder.TestDatabase;
import io.github.warfolame.moveorder.domain.Crew;
import io.github.warfolame.moveorder.domain.CrewBusy;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.CustomerNotifications;
import io.github.warfolame.moveorder.domain.DepositPayments;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.EventType;
import io.github.warfolame.moveorder.domain.MoveDetails;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.persistence.CrewJdbc;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Two things around booking a crew that only a real database shows.
 *
 * <p>The SMS to the customer is a side effect: it is sent after the commit, a failed SMS is logged and
 * counted, and the booking stays. A booking that rolls back sends nothing.
 *
 * <p>Two dispatchers booking the same crew for the same day at the same moment: the
 * {@code UNIQUE (crew_id, move_date)} constraint decides, one wins and the other gets {@link CrewBusy}.
 */
@SpringBootTest
class ScheduleSideEffectsTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Almaty"));

    @Autowired
    private MoveOrderService service;

    @Autowired
    private CrewJdbc crews;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MeterRegistry meters;

    @MockitoBean
    private DepositPayments payments;

    @MockitoBean
    private CustomerNotifications notifications;

    private final Crew alatau = new Crew(CrewId.newId(), "Alatau", 3, "GAZelle Next, 4 m", true);

    @BeforeEach
    void cleanDatabase() {
        TestDatabase.clean(jdbc);
        crews.insert(alatau);
    }

    private MoveOrderId paidOrder(String key) {
        MoveOrderId id = MoveOrderId.newId();
        service.register(id, new MoveOrderNumber(key), null,
                new MoveDetails("Aigerim Sadykova", "+7 701 555 0101", "Abay 10", "Dostyk 5", 3, 6, 4, false), "aliya");
        service.recordDeposit(id, "aliya");
        return id;
    }

    private double failedNotifications() {
        return meters.counter("notifications", "outcome", "failed").count();
    }

    @Test
    void theCustomerIsNotifiedAfterTheBookingIsCommitted() {
        MoveOrderId id = paidOrder("MO-2026-0042");

        service.schedule(id, alatau.id(), TODAY, "aliya");

        verify(notifications).notify(new MoveOrderNumber("MO-2026-0042"), EventType.SCHEDULED);
    }

    @Test
    void aFailedNotificationIsCountedAndTheBookingStays() {
        MoveOrderId id = paidOrder("MO-2026-0042");
        doThrow(new DownstreamUnavailable("sms gateway timeout")).when(notifications).notify(any(), any());
        double before = failedNotifications();

        service.schedule(id, alatau.id(), TODAY, "aliya");

        assertEquals(MoveOrderStatus.SCHEDULED, service.get(id).status());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM crew_booking", Integer.class));
        assertEquals(before + 1, failedNotifications());
    }

    @Test
    void aBookingThatRollsBackSendsNothing() {
        service.schedule(paidOrder("MO-2026-0042"), alatau.id(), TODAY, "aliya");
        MoveOrderId second = paidOrder("MO-2026-0043");

        assertThrows(CrewBusy.class, () -> service.schedule(second, alatau.id(), TODAY, "aliya"));

        verify(notifications, never()).notify(eq(new MoveOrderNumber("MO-2026-0043")), any());
        assertEquals(MoveOrderStatus.REQUESTED, service.get(second).status());
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM move_order_event WHERE type = 'SCHEDULED' AND move_order_id = ?",
                Integer.class, second.value()));
    }

    @Test
    void twoDispatchersOneCrewOneDayOnlyOneWins() throws Exception {
        List<MoveOrderId> orders = List.of(paidOrder("MO-2026-0042"), paidOrder("MO-2026-0043"));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> calls = new ArrayList<>();
            for (MoveOrderId order : orders) {
                calls.add(pool.submit((Callable<Object>) () -> {
                    start.await();
                    return service.schedule(order, alatau.id(), TODAY, "aliya");
                }));
            }
            start.countDown();

            int booked = 0;
            int busy = 0;
            for (Future<?> call : calls) {
                try {
                    call.get(20, TimeUnit.SECONDS);
                    booked++;
                } catch (ExecutionException e) {
                    assertEquals(CrewBusy.class, e.getCause().getClass(), "the loser gets CrewBusy, not a 500");
                    busy++;
                }
            }
            assertEquals(1, booked);
            assertEquals(1, busy);
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM crew_booking", Integer.class));
        } finally {
            pool.shutdownNow();
        }
    }
}
