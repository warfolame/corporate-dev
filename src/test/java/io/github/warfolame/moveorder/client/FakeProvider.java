package io.github.warfolame.moveorder.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A payment provider on a real socket: the JDK's {@link HttpServer} on {@code 127.0.0.1} and a free
 * port, no extra jar. It answers {@code POST /settlements} with the status the test chose, after the
 * delay the test chose, and remembers every request so a test can count them.
 */
public final class FakeProvider implements AutoCloseable {

    /** One request as the provider saw it. */
    public record Received(String method, String path, String correlationId, String contentType, String body) {
    }

    private final HttpServer server;
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private volatile int status = 201;
    private volatile Duration delay = Duration.ZERO;

    private FakeProvider() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(PaymentsClient.SETTLEMENTS, this::handle);
        server.setExecutor(threads);
        server.start();
    }

    public static FakeProvider start() throws IOException {
        return new FakeProvider();
    }

    /** Back to "201 at once" with no requests seen. */
    public FakeProvider reset() {
        received.clear();
        status = 201;
        delay = Duration.ZERO;
        return this;
    }

    public FakeProvider answer(int status) {
        this.status = status;
        return this;
    }

    public FakeProvider after(Duration delay) {
        this.delay = delay;
        return this;
    }

    public int requests() {
        return received.size();
    }

    public Received last() {
        return received.getLast();
    }

    /** {@code http://127.0.0.1:<port>}, built from the bound address: no URL is typed here. */
    public URI baseUrl() {
        InetSocketAddress address = server.getAddress();
        try {
            return new URI("http", null, address.getHostString(), address.getPort(), null, null, null);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange; InputStream in = exchange.getRequestBody()) {
            received.add(new Received(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("X-Correlation-Id"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    new String(in.readAllBytes(), StandardCharsets.UTF_8)));
            sleep(delay);
            exchange.sendResponseHeaders(status, -1);
        }
    }

    private static void sleep(Duration delay) {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
