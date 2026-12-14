package io.github.warfolame.moveorder.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

/**
 * 401 and 403 from the filter chain, as our usual {@link ErrorBody}. These happen before any
 * controller, so {@code @RestControllerAdvice} never sees them, and Spring's default body is empty.
 *
 * <ul>
 *   <li>no {@code Authorization: Bearer}, not a JWT, wrong signature, expired, other issuer:
 *       401 {@code UNAUTHENTICATED} "valid token required"</li>
 *   <li>a valid token whose role the rule does not allow: 403 {@code FORBIDDEN} "not allowed for your role"</li>
 * </ul>
 *
 * The token itself is never logged and never echoed. The {@code correlationId} is the one
 * {@link CorrelationFilter} chose before this chain ran; this class mints none.
 */
public class SecurityErrors implements AuthenticationEntryPoint, AccessDeniedHandler {

    static final String TOKEN_REQUIRED = "valid token required";
    static final String NOT_ALLOWED = "not allowed for your role";

    private static final Logger log = LoggerFactory.getLogger(SecurityErrors.class);

    private final JsonMapper json;

    public SecurityErrors(JsonMapper json) {
        this.json = json;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException e) throws IOException {
        log.info("401 {} {}", request.getMethod(), request.getRequestURI());
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        write(response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", TOKEN_REQUIRED);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException e) throws IOException {
        log.info("403 {} {} for {}", request.getMethod(), request.getRequestURI(), request.getRemoteUser());
        write(response, HttpStatus.FORBIDDEN, "FORBIDDEN", NOT_ALLOWED);
    }

    /** The response header {@code X-Correlation-Id} is already set by {@link CorrelationFilter}. */
    private void write(HttpServletResponse response, HttpStatus status, String code, String message)
            throws IOException {
        String correlationId = ApiErrorAdvice.correlation();
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        json.writeValue(response.getOutputStream(), new ErrorBody(code, message, correlationId));
    }
}
