package io.github.warfolame.moveorder.persistence;

import io.github.warfolame.moveorder.domain.DuplicateStaff;
import io.github.warfolame.moveorder.domain.StaffMember;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The {@code app_user} table (Flyway {@code V5}). It stores a BCrypt hash, never a password; the
 * hash leaves this class only towards Spring Security's login check ({@link #findLogin}).
 */
@Repository
public class StaffJdbc {

    /**
     * What the login check needs. Package-private fields are not needed elsewhere.
     *
     * @param passwordHash {@code {bcrypt}$2a$10$...}
     */
    public record Login(String username, String passwordHash, String role, boolean enabled) {

        /** The hash stays out of logs and debugger strings. */
        @Override
        public String toString() {
            return "Login[username=" + username + ", role=" + role + ", enabled=" + enabled + "]";
        }
    }

    private final JdbcTemplate jdbc;

    public StaffJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @throws DuplicateStaff if the username is taken */
    public void insert(String username, String passwordHash, String role, String createdBy) {
        try {
            jdbc.update("INSERT INTO app_user (username, password_hash, role, created_by) VALUES (?, ?, ?, ?)",
                    username, passwordHash, role, createdBy);
        } catch (DuplicateKeyException e) {
            throw new DuplicateStaff(username, e);
        }
    }

    public Optional<Login> findLogin(String username) {
        return jdbc.query("SELECT username, password_hash, role, enabled FROM app_user WHERE username = ?",
                (rs, n) -> new Login(rs.getString("username"), rs.getString("password_hash"),
                        rs.getString("role"), rs.getBoolean("enabled")),
                username).stream().findFirst();
    }

    public List<StaffMember> findAll() {
        return jdbc.query("SELECT username, role, enabled, created_by, created_at FROM app_user ORDER BY username",
                (rs, n) -> new StaffMember(rs.getString("username"), rs.getString("role"), rs.getBoolean("enabled"),
                        rs.getString("created_by"), rs.getObject("created_at", OffsetDateTime.class).toInstant()));
    }

    /** @return true if the user exists */
    public boolean setEnabled(String username, boolean enabled) {
        return jdbc.update("UPDATE app_user SET enabled = ? WHERE username = ?", enabled, username) == 1;
    }

    public long countManagers() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM app_user WHERE role = 'MANAGER' AND enabled", Long.class);
        return n == null ? 0 : n;
    }
}
