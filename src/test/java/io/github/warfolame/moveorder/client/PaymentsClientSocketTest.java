package io.github.warfolame.moveorder.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.warfolame.moveorder.config.DownstreamProperties;
import io.github.warfolame.moveorder.config.PaymentsConfig;
import io.github.warfolame.moveorder.domain.DownstreamRejected;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;

/**
 * {@link PaymentsClient} against a real socket on {@code 127.0.0.1}. No Spring context and no
 * PostgreSQL: the client is built by the same {@link PaymentsConfig#downstream} the bean uses, with
 * {@code RestClient.builder()} instead of Boot's builder. The 200ms timeout exists only here; the
 * dev yaml stays at 2s.
 */
class PaymentsClientSocketTest {

    private static final MoveOrderNumber NUMBER = new MoveOrderNumber("MO-2026-0042");

    private FakeProvider provider;

    @BeforeEach
    void startProvider() throws IOException {
        provider = FakeProvider.start();
    }

    @AfterEach
    void stopProvider() {
        provider.close();
        MDC.clear();
    }

    private static PaymentsClient client(URI baseUrl, Duration timeout) {
        RestClient rest = PaymentsConfig.downstream(RestClient.builder(), new DownstreamProperties(baseUrl, timeout));
        return new PaymentsClient(rest);
    }

    private PaymentsClient client() {
        return client(provider.baseUrl(), Duration.ofSeconds(2));
    }

    /** The provider sleeps one second; the client gives up at 200ms and says "unavailable". */
    @Test
    void aSlowProviderIsATimeoutAt200ms() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/settlements", ex -> {
            calls.incrementAndGet();
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
        try {
            URI baseUrl = new URI("http", null, "127.0.0.1", server.getAddress().getPort(), null, null, null);
            PaymentsClient client = client(baseUrl, Duration.ofMillis(200));

            long started = System.nanoTime();
            DownstreamUnavailable error = assertThrows(DownstreamUnavailable.class, () -> client.settle(NUMBER));
            Duration waited = Duration.ofNanos(System.nanoTime() - started);

            assertEquals("downstream timeout", error.getMessage());
            assertTrue(waited.compareTo(Duration.ofMillis(900)) < 0, "gave up after " + waited);
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    /** The failure is the status, not the clock: a fast 503 with the 2s timeout, sent exactly once. */
    @Test
    void a503IsUnavailableAndThePostIsSentOnce() {
        provider.answer(503);

        DownstreamUnavailable error = assertThrows(DownstreamUnavailable.class, () -> client().settle(NUMBER));

        assertEquals("downstream 503", error.getMessage());
        assertEquals(1, provider.requests());
    }

    @ParameterizedTest(name = "{0} is unavailable, one POST")
    @ValueSource(ints = {429, 500, 502, 503, 504})
    void tryLaterAnswersAreUnavailable(int status) {
        provider.answer(status);

        assertThrows(DownstreamUnavailable.class, () -> client().settle(NUMBER));
        assertEquals(1, provider.requests());
    }

    @ParameterizedTest(name = "{0} is rejected, one POST")
    @ValueSource(ints = {400, 401, 404, 409, 422})
    void otherClientErrorsAreRejected(int status) {
        provider.answer(status);

        DownstreamRejected error = assertThrows(DownstreamRejected.class, () -> client().settle(NUMBER));

        assertEquals("downstream " + status, error.getMessage());
        assertEquals(1, provider.requests());
    }

    /** Nobody listens on the port: no status at all, the same "try later" as a timeout. */
    @Test
    void aRefusedConnectionIsUnavailable() {
        URI nobody = provider.baseUrl();
        provider.close();

        DownstreamUnavailable error = assertThrows(DownstreamUnavailable.class,
                () -> client(nobody, Duration.ofSeconds(2)).settle(NUMBER));

        assertEquals("downstream unreachable", error.getMessage());
    }

    @ParameterizedTest(name = "{0} in time is done")
    @ValueSource(ints = {200, 201, 204})
    void a2xxInTimeIsDone(int status) {
        provider.answer(status);

        assertDoesNotThrow(() -> client().settle(NUMBER));
        assertEquals(1, provider.requests());
    }

    /** The provider sees our path, JSON with the business key only, and the request's correlation id. */
    @Test
    void thePostCarriesTheNumberAndTheCorrelationId() {
        MDC.put("correlationId", "move-4421");

        client().settle(NUMBER);

        FakeProvider.Received request = provider.last();
        assertEquals("POST", request.method());
        assertEquals("/settlements", request.path());
        assertEquals("move-4421", request.correlationId());
        assertTrue(request.contentType().startsWith("application/json"), request.contentType());
        assertEquals("{\"orderNumber\":\"MO-2026-0042\"}", request.body());
    }

    /** Outside a request (no MDC) the header is simply not sent; nothing is invented here. */
    @Test
    void noCorrelationIdOutsideARequest() {
        client().settle(NUMBER);

        assertNull(provider.last().correlationId());
    }

    @Test
    void mapSplitsTryLaterFromRefused() {
        assertInstanceOf(DownstreamUnavailable.class, PaymentsClient.map(429));
        assertInstanceOf(DownstreamUnavailable.class, PaymentsClient.map(500));
        assertInstanceOf(DownstreamUnavailable.class, PaymentsClient.map(599));
        assertInstanceOf(DownstreamRejected.class, PaymentsClient.map(400));
        assertInstanceOf(DownstreamRejected.class, PaymentsClient.map(428));
        assertInstanceOf(DownstreamRejected.class, PaymentsClient.map(499));
        assertFalse(PaymentsClient.map(404) instanceof DownstreamUnavailable);
    }
}
