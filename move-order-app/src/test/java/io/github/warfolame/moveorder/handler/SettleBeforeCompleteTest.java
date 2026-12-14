package io.github.warfolame.moveorder.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.warfolame.moveorder.TestDatabase;
import io.github.warfolame.moveorder.client.FakeProvider;
import io.github.warfolame.moveorder.config.Application;
import io.github.warfolame.moveorder.domain.MoveOrder;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.persistence.MoveOrderEntity;
import io.github.warfolame.moveorder.persistence.MoveOrderJdbc;
import io.github.warfolame.moveorder.persistence.MoveOrderRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The README "Downstream" column, locked end to end: the whole application on PostgreSQL, real logins,
 * and the payment provider on a real socket ({@link FakeProvider}). Only the provider's address is
 * changed for this test; the timeout is the dev yaml's 2s.
 *
 * <p>Settling is a <b>required</b> call before COMPLETED: if it fails, the move is not completed,
 * the row stays IN_PROGRESS, and the POST was sent once.
 */
@SpringBootTest(classes = Application.class)
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class SettleBeforeCompleteTest {

    private static final String TITLE = "2-room flat: Abay 10 -> Dostyk 5";

    private static final FakeProvider PROVIDER = startProvider();

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry registry) {
        registry.add("app.downstream.base-url", () -> PROVIDER.baseUrl().toString());
    }

    @AfterAll
    static void stopProvider() {
        PROVIDER.close();
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MoveOrderJdbc orders;

    @Autowired
    private MoveOrderRepository rows;

    @Autowired
    private JdbcTemplate jdbc;

    private MoveOrder inProgress;

    @BeforeEach
    void cleanDatabaseAndProvider() throws IOException {
        PROVIDER.reset();
        TestDatabase.clean(jdbc);
        inProgress = MoveOrder.requested(MoveOrderId.newId(), new MoveOrderNumber("MO-2026-0042"), TITLE)
                .payDeposit()
                .withStatus(MoveOrderStatus.IN_PROGRESS);
        rows.saveAndFlush(MoveOrderEntity.of(inProgress));
    }

    private static FakeProvider startProvider() {
        try {
            return FakeProvider.start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String token(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"%s\", \"password\": \"%s\"}".formatted(username, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private ResultActions complete(MoveOrder order, String token, String correlationId) throws Exception {
        return mvc.perform(post("/api/v1/move-orders/" + order.id().value() + "/complete")
                .header("Authorization", "Bearer " + token)
                .header("X-Correlation-Id", correlationId));
    }

    private MoveOrderStatus stored(MoveOrder order) {
        return orders.findById(order.id()).orElseThrow().status();
    }

    // ---------------------------------------------------------------- the provider says yes

    @Test
    void settledInTimeTheOrderIsCompleted() throws Exception {
        complete(inProgress, token("nurlan", "manager-dev"), "move-4421")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        assertEquals(MoveOrderStatus.COMPLETED, stored(inProgress));
        assertEquals(1, PROVIDER.requests());
        FakeProvider.Received sent = PROVIDER.last();
        assertEquals("POST", sent.method());
        assertEquals("/settlements", sent.path());
        assertEquals("{\"orderNumber\":\"MO-2026-0042\"}", sent.body());
    }

    /** The id the caller sent is the id the provider receives: one id across both systems. */
    @Test
    void theProviderGetsTheCallersCorrelationId() throws Exception {
        complete(inProgress, token("nurlan", "manager-dev"), "move-4421")
                .andExpect(header().string("X-Correlation-Id", "move-4421"));

        assertEquals("move-4421", PROVIDER.last().correlationId());
    }

    /** A safe retry from the page: the row already moved, so the provider is not asked twice. */
    @Test
    void completingTwiceSettlesOnce() throws Exception {
        String nurlan = token("nurlan", "manager-dev");
        complete(inProgress, nurlan, "move-4421").andExpect(status().isOk());

        complete(inProgress, nurlan, "move-4422")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        assertEquals(1, PROVIDER.requests());
        assertEquals(MoveOrderStatus.COMPLETED, stored(inProgress));
    }

    // ---------------------------------------------------------------- the provider fails: the move is not completed

    @Test
    void a503FromTheProviderIs503AndTheRowStays(CapturedOutput output) throws Exception {
        PROVIDER.answer(503);
        String nurlan = token("nurlan", "manager-dev");

        complete(inProgress, nurlan, "move-4423")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.message").value("downstream unavailable"))
                .andExpect(jsonPath("$.correlationId").value("move-4423"));

        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
        assertEquals(1, PROVIDER.requests());

        String line = output.getAll().lines()
                .filter(l -> l.contains("settlement failed"))
                .findFirst().orElseThrow();
        assertTrue(line.contains("correlationId=move-4423"), line);
        assertTrue(line.contains("stays IN_PROGRESS"), line);
        assertTrue(line.contains("downstream 503"), line);
        assertFalse(output.getAll().contains(TITLE));
        assertFalse(output.getAll().contains(nurlan));
        assertFalse(output.getAll().contains("Bearer"));
        assertFalse(output.getAll().contains("manager-dev"));
    }

    /** The dev yaml's 2s, a provider that needs 3s: a timeout, the same 503, the same row. */
    @Test
    void aSlowProviderIs503AndTheRowStays() throws Exception {
        PROVIDER.after(Duration.ofSeconds(3));

        complete(inProgress, token("nurlan", "manager-dev"), "move-4424")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.correlationId").value("move-4424"));

        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
        assertEquals(1, PROVIDER.requests());
    }

    @Test
    void a400FromTheProviderIs422AndTheRowStays() throws Exception {
        PROVIDER.answer(400);

        complete(inProgress, token("nurlan", "manager-dev"), "move-4425")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM_REJECTED"))
                .andExpect(jsonPath("$.message").value("downstream rejected the request"))
                .andExpect(jsonPath("$.correlationId").value("move-4425"));

        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
        assertEquals(1, PROVIDER.requests());
    }

    /** No loop inside: a second POST happens only when the caller asks again, as a new request. */
    @Test
    void afterA503TheCallerMayTryAgain() throws Exception {
        String nurlan = token("nurlan", "manager-dev");
        PROVIDER.answer(503);
        complete(inProgress, nurlan, "move-4426").andExpect(status().isServiceUnavailable());
        assertEquals(1, PROVIDER.requests());

        PROVIDER.answer(201);
        complete(inProgress, nurlan, "move-4427").andExpect(status().isOk());

        assertEquals(2, PROVIDER.requests());
        assertEquals(MoveOrderStatus.COMPLETED, stored(inProgress));
    }

    // ---------------------------------------------------------------- the provider is not asked at all

    @Test
    void aRequestedOrderIs409AndTheProviderIsNotCalled() throws Exception {
        MoveOrder requested = MoveOrder.requested(MoveOrderId.newId(), new MoveOrderNumber("MO-2026-0043"), "Office");
        rows.saveAndFlush(MoveOrderEntity.of(requested));

        complete(requested, token("nurlan", "manager-dev"), "move-4428")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        assertEquals(0, PROVIDER.requests());
    }

    @Test
    void aDispatcherIs403AndTheProviderIsNotCalled() throws Exception {
        complete(inProgress, token("aliya", "dispatcher-dev"), "move-4429")
                .andExpect(status().isForbidden());

        assertEquals(0, PROVIDER.requests());
        assertEquals(MoveOrderStatus.IN_PROGRESS, stored(inProgress));
    }

    // ---------------------------------------------------------------- contract

    @Test
    void theContractListsTheDownstreamStatusesOnComplete() throws Exception {
        String complete = "$.paths['/api/v1/move-orders/{id}/complete'].post.responses";
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(complete + "['200']").exists())
                .andExpect(jsonPath(complete + "['409']").exists())
                .andExpect(jsonPath(complete + "['422']").exists())
                .andExpect(jsonPath(complete + "['503']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/move-orders'].post.responses['503']").doesNotExist());
    }
}
