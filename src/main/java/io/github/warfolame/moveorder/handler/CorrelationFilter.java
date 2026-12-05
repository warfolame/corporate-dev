package io.github.warfolame.moveorder.handler;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Chooses the one correlation id of a request, before anything else runs. {@code HIGHEST_PRECEDENCE}
 * puts it in front of Spring Security, so a 401 or 403 written by {@link SecurityErrors} already has it.
 *
 * <p>The id is echoed as {@code X-Correlation-Id} and put into the MDC under {@code correlationId}.
 * From there the advice and the security handlers read it for the error body ({@link #current()}),
 * the log pattern prints it ({@code %X{correlationId}}), and the outbound call to the payment
 * provider repeats it. Nobody else mints an id.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";

    public static final String MDC_KEY = "correlationId";

    /** What {@link #current()} returns when the filter did not run: a bug, not a request. */
    static final String MISSING = "missing";

    private static final int MAX_LENGTH = 64;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = clean(request.getHeader(HEADER));
        response.setHeader(HEADER, id);
        MDC.put(MDC_KEY, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }

    /**
     * The caller's id if it is usable, otherwise one new UUID. Blank, longer than 64, or with a space
     * or a control character (a forged log line) is not usable.
     */
    static String clean(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > MAX_LENGTH) {
            return UUID.randomUUID().toString();
        }
        if (raw.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c))) {
            return UUID.randomUUID().toString();
        }
        return raw;
    }

    /** The id this filter chose for the current request. The same reader for the advice, 401 and 403. */
    public static String current() {
        String id = MDC.get(MDC_KEY);
        return id == null || id.isBlank() ? MISSING : id;
    }
}
