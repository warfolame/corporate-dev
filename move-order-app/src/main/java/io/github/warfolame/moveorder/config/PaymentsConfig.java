package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.client.PaymentsClient;
import io.github.warfolame.moveorder.domain.DepositConfirmation;
import io.github.warfolame.moveorder.domain.DepositPayments;
import io.github.warfolame.moveorder.handler.CorrelationFilter;
import java.net.URI;
import java.time.Duration;
import org.slf4j.MDC;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Wires the outbound payments port: the yaml values in {@link DownstreamProperties} become one
 * {@link RestClient}, that client goes into {@link PaymentsClient}, and the port goes into
 * {@link MoveOrderService} and {@link DepositConfirmation}.
 */
@Configuration
@EnableConfigurationProperties(DownstreamProperties.class)
public class PaymentsConfig {

    /**
     * The builder is Boot's own {@code RestClient.Builder}, so every call is observed by Micrometer
     * (timer {@code http.client.requests}, in-process: {@code /actuator/metrics} is not exposed).
     */
    @Bean
    public DepositPayments depositPayments(RestClient.Builder builder, DownstreamProperties downstream) {
        return new PaymentsClient(downstream(builder, downstream));
    }

    @Bean
    public DepositConfirmation depositConfirmation(DepositPayments payments) {
        return new DepositConfirmation(payments);
    }

    /**
     * The client for the payment provider: base URL from yaml, connect timeout and read timeout both
     * {@code app.downstream.timeout} (2s in dev), and the request's correlation id repeated on the
     * outbound call. The timeout test calls this with {@code RestClient.builder()} and 200ms, without Spring.
     */
    public static RestClient downstream(RestClient.Builder builder, DownstreamProperties props) {
        return downstream(builder, props.baseUrl(), props.timeout());
    }

    /** The same client shape for any system we call: base URL, one timeout, the correlation id. */
    public static RestClient downstream(RestClient.Builder builder, URI baseUrl, Duration timeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        return builder
                .baseUrl(baseUrl.toString())
                .requestFactory(factory)
                .requestInterceptor((request, body, execution) -> {
                    String id = MDC.get(CorrelationFilter.MDC_KEY);
                    if (id != null) {
                        request.getHeaders().set(CorrelationFilter.HEADER, id);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }
}
