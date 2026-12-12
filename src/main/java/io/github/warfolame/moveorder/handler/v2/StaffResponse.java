package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.domain.StaffMember;
import java.time.Instant;

/** A login, as the staff list shows it. No password, no hash. */
public record StaffResponse(String username, String role, boolean enabled, String createdBy, Instant createdAt) {

    static StaffResponse from(StaffMember member) {
        return new StaffResponse(member.username(), member.role(), member.enabled(), member.createdBy(), member.createdAt());
    }
}
