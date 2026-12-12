/**
 * API v2, the whole back office: {@code /api/v2/move-orders} (create with the move, list, card,
 * deposit, schedule, start, complete, cancel, history), {@code /api/v2/quotes}, {@code /api/v2/crews},
 * {@code /api/v2/reports} and {@code /api/v2/staff}. API v1 ({@code ..handler.MoveOrderController})
 * stays as it was for old clients, marked deprecated. Both versions call the same services, and the
 * one {@code ApiErrorAdvice} answers errors for both with the same {@code code / message / correlationId}.
 */
package io.github.warfolame.moveorder.handler.v2;
