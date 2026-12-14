package io.github.warfolame.moveorder.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.warfolame.moveorder.TestDatabase;
import io.github.warfolame.moveorder.domain.DepositPayments;
import io.github.warfolame.moveorder.domain.DownstreamRejected;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.MoveOrder;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import io.github.warfolame.moveorder.domain.MoveOrderNotFound;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.domain.TransitionNotAllowed;
import io.github.warfolame.moveorder.persistence.MoveOrderEntity;
import io.github.warfolame.moveorder.persistence.MoveOrderJdbc;
import io.github.warfolame.moveorder.persistence.MoveOrderRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The second lock and the status change, without HTTP: {@code @PreAuthorize} on
 * {@link MoveOrderService#complete} against the real PostgreSQL. Even if a URL rule were
 * forgotten, a dispatcher could not complete an order through the service.
 *
 * <p>Lab 6: the README "Downstream" column at the service. The payment provider is a mocked port
 * here ({@code SettleBeforeCompleteTest} uses a real socket): settling is required before COMPLETED,
 * so when it fails the row stays IN_PROGRESS, and a completed order is never settled twice.
 */
@SpringBootTest
class CompleteMoveOrderTest {

    @Autowired
    private MoveOrderService service;

    @Autowired
    private MoveOrderJdbc orders;

    @Autowired
    private MoveOrderRepository rows;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private DepositPayments payments;

    private final MoveOrder inProgress = MoveOrder.requested(
                    MoveOrderId.newId(), new MoveOrderNumber("MO-2026-0042"), "2-room flat: Abay 10 -> Dostyk 5")
            .payDeposit()
            .withStatus(MoveOrderStatus.IN_PROGRESS);

    @BeforeEach
    void cleanDatabase() {
        TestDatabase.clean(jdbc);
        rows.saveAndFlush(MoveOrderEntity.of(inProgress));
    }

    private MoveOrderStatus stored(MoveOrder order) {
        return orders.findById(order.id()).orElseThrow().status();
    }

    @Test
    void nobodySignedInCannotComplete() {
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                () -> service.complete(inProgress.id(), "nobody"));

        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
        verifyNoInteractions(payments);
    }

    @Test
    @WithMockUser(username = "aliya", roles = Roles.DISPATCHER)
    void dispatcherIsStoppedBeforeTheMethodRuns() {
        assertThrows(AccessDeniedException.class, () -> service.complete(inProgress.id(), "aliya"));

        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
        verifyNoInteractions(payments);
    }

    @Test
    @WithMockUser(username = "nurlan", roles = Roles.MANAGER)
    void managerCompletesAndTheRowIsWritten() {
        MoveOrder completed = service.complete(inProgress.id(), "nurlan");

        assertEquals(MoveOrderStatus.COMPLETED, completed.status());
        assertEquals(MoveOrderStatus.COMPLETED, stored(inProgress));
        verify(payments).settle(inProgress.number());
    }

    @Test
    @WithMockUser(username = "nurlan", roles = Roles.MANAGER)
    void providerUnavailableLeavesTheRowInProgress() {
        doThrow(new DownstreamUnavailable("downstream timeout")).when(payments).settle(inProgress.number());

        assertThrows(DownstreamUnavailable.class, () -> service.complete(inProgress.id(), "nurlan"));

        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
        verify(payments).settle(inProgress.number());
    }

    @Test
    @WithMockUser(username = "nurlan", roles = Roles.MANAGER)
    void providerRejectionLeavesTheRowInProgress() {
        doThrow(new DownstreamRejected("downstream 400")).when(payments).settle(inProgress.number());

        assertThrows(DownstreamRejected.class, () -> service.complete(inProgress.id(), "nurlan"));

        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
        verify(payments).settle(inProgress.number());
    }

    /** The row already moved: the service returns it and does not ask the provider again. */
    @Test
    @WithMockUser(username = "nurlan", roles = Roles.MANAGER)
    void anAlreadyCompletedOrderIsReturnedWithoutASecondSettlement() {
        service.complete(inProgress.id(), "nurlan");

        MoveOrder again = service.complete(inProgress.id(), "nurlan");

        assertEquals(MoveOrderStatus.COMPLETED, again.status());
        verify(payments).settle(inProgress.number());
    }

    @Test
    @WithMockUser(username = "nurlan", roles = Roles.MANAGER)
    void thePolicyStillDecidesForAManager() {
        MoveOrder requested = MoveOrder.requested(MoveOrderId.newId(), new MoveOrderNumber("MO-2026-0043"), "Office");
        rows.saveAndFlush(MoveOrderEntity.of(requested));

        assertThrows(TransitionNotAllowed.class, () -> service.complete(requested.id(), "nurlan"));

        assertEquals(MoveOrderStatus.REQUESTED, stored(requested));
        verifyNoInteractions(payments);
    }

    @Test
    @WithMockUser(username = "nurlan", roles = Roles.MANAGER)
    void unknownOrderIsNotFound() {
        assertThrows(MoveOrderNotFound.class, () -> service.complete(MoveOrderId.newId(), "nurlan"));
    }

    /** db/dev/afterMigrate.sql, run by Flyway after every migrate in dev: the demo orders are reset on every start. */
    @Test
    @WithMockUser(username = "nurlan", roles = Roles.MANAGER)
    void theDevDemoOrderIsBackInProgressAfterEveryStart() throws IOException {
        String seed = Files.readString(Path.of("src/main/resources/db/dev/afterMigrate.sql"));
        MoveOrderId demo = new MoveOrderId(java.util.UUID.fromString("5eed0001-2026-4000-8000-000000000001"));

        jdbc.execute(seed);
        service.complete(demo, "nurlan");
        jdbc.execute(seed);

        MoveOrder reset = orders.findById(demo).orElseThrow();
        assertEquals(MoveOrderStatus.IN_PROGRESS, reset.status());
        assertEquals("MO-2026-0001", reset.number().value());
        assertEquals(1, rows.countByBusinessKey(new MoveOrderNumber("MO-2026-0001").value()));
    }
}
