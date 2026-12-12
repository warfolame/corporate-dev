package io.github.warfolame.moveorder.handler.v2;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code POST /api/v2/staff}, manager only. The password is hashed at once and never stored or logged as text. */
public record CreateStaffRequest(
        @NotBlank @Pattern(regexp = "^[a-z][a-z0-9._-]{2,31}$", message = "must be 3..32 characters: a-z first, then a-z, 0-9, '.', '_' or '-'")
        @Schema(example = "dana") String username,
        @NotBlank @Size(min = 10, max = 72) @Schema(example = "correct-horse-battery") String password,
        @NotBlank @Pattern(regexp = "^(DISPATCHER|MANAGER)$", message = "must be DISPATCHER or MANAGER")
        @Schema(example = "DISPATCHER") String role) {

    /** The password stays out of logs. */
    @Override
    public String toString() {
        return "CreateStaffRequest[username=" + username + ", role=" + role + "]";
    }
}
