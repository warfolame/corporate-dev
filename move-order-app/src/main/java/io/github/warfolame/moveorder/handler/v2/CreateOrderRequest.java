package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.MoveDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * {@code POST /api/v2/move-orders}. The client chooses the business key, so sending the same form
 * twice is one order and one 409 {@code DUPLICATE}, never two orders.
 */
public record CreateOrderRequest(
        @NotBlank @Size(max = 40) @Schema(example = "MO-2026-0042") String businessKey,
        @Size(max = 120) @Schema(description = "optional; default: '3-room: <from> -> <to>'") String title,
        @NotBlank @Size(max = 80) @Schema(example = "Aigerim Sadykova") String customerName,
        @NotBlank @Pattern(regexp = "^\\+?[0-9][0-9 ()-]{9,19}$", message = "must be a phone number")
        @Schema(example = "+7 701 555 0101") String customerPhone,
        @NotBlank @Size(max = 120) @Schema(example = "Abay 10, Almaty") String fromAddress,
        @NotBlank @Size(max = 120) @Schema(example = "Dostyk 5, Almaty") String toAddress,
        @NotNull @Min(1) @Max(10) @Schema(example = "3") Integer rooms,
        @NotNull @Min(0) @Max(2000) @Schema(example = "6") Integer distanceKm,
        @NotNull @Min(1) @Max(40) @Schema(example = "4") Integer floor,
        @NotNull @Schema(example = "true") Boolean elevator) {

    MoveDetails details() {
        return new MoveDetails(customerName, customerPhone, fromAddress, toAddress, rooms, distanceKm, floor, elevator);
    }
}
