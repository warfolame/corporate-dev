package io.github.warfolame.moveorder.handler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Backward compatibility, said out loud. API v1 still answers exactly as before (same paths, same
 * JSON, same codes), and every v1 move-order answer carries three headers a client can read:
 * <pre>
 * Deprecation: @1797033600                           (RFC 9745: deprecated since 2026-12-12)
 * Sunset: Tue, 01 Jun 2027 00:00:00 GMT              (RFC 8594: may stop answering after this)
 * Link: &lt;/api/v2/move-orders&gt;; rel="successor-version"
 * </pre>
 * Nothing in the body changes, so an old client that ignores headers is not broken.
 */
@Component
public class ApiVersionHeaders implements WebMvcConfigurer {

    static final LocalDate DEPRECATED_SINCE = LocalDate.of(2026, 12, 12);
    static final LocalDate SUNSET = LocalDate.of(2027, 6, 1);
    static final String SUCCESSOR = "</api/v2/move-orders>; rel=\"successor-version\"";

    static final String DEPRECATION_VALUE = "@" + DEPRECATED_SINCE.atStartOfDay(ZoneOffset.UTC).toEpochSecond();
    /** An HTTP-date (RFC 9110): two-digit day, English names, GMT. */
    static final String SUNSET_VALUE = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.ENGLISH)
            .format(SUNSET.atStartOfDay(ZoneOffset.UTC));

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                response.setHeader("Deprecation", DEPRECATION_VALUE);
                response.setHeader("Sunset", SUNSET_VALUE);
                response.setHeader("Link", SUCCESSOR);
                return true;
            }
        }).addPathPatterns("/api/v1/move-orders", "/api/v1/move-orders/**");
    }
}
