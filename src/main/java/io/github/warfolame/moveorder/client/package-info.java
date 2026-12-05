/**
 * Calls to other systems over HTTP. {@code PaymentsClient} is the adapter for the domain port
 * {@code DepositPayments}: one {@code POST /settlements} with the {@code RestClient} that
 * {@code PaymentsConfig} builds from {@code DownstreamProperties} (base URL and timeout from yaml).
 * Timeouts and HTTP errors leave this package as {@code DownstreamUnavailable} or
 * {@code DownstreamRejected}, never as a Spring exception.
 */
package io.github.warfolame.moveorder.client;
