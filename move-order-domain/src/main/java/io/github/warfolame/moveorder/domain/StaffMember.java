package io.github.warfolame.moveorder.domain;

import java.time.Instant;

/**
 * A person who may log in, as the staff list shows them. No password and no hash here:
 * the hash stays in the {@code app_user} table and in Spring Security's {@code UserDetails}.
 *
 * @param username  the login name, also {@code sub} in the token
 * @param role      {@code DISPATCHER} or {@code MANAGER}
 * @param enabled   a disabled user cannot log in
 * @param createdBy who added them ({@code bootstrap} for the first manager)
 * @param createdAt when
 */
public record StaffMember(String username, String role, boolean enabled, String createdBy, Instant createdAt) {
}
