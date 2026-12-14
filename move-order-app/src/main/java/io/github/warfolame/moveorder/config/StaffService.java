package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.domain.DuplicateStaff;
import io.github.warfolame.moveorder.domain.InvalidInput;
import io.github.warfolame.moveorder.domain.StaffMember;
import io.github.warfolame.moveorder.domain.StaffNotFound;
import io.github.warfolame.moveorder.persistence.StaffJdbc;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may log in. A manager adds dispatchers and managers and can switch a login off; nobody else
 * can, here and on the URL. Passwords are stored as BCrypt hashes and never logged.
 */
@Service
public class StaffService {

    private static final Logger log = LoggerFactory.getLogger(StaffService.class);

    /** The same rule as the CHECK on app_user.username (V5). */
    static final Pattern USERNAME = Pattern.compile("^[a-z][a-z0-9._-]{2,31}$");

    static final int MIN_PASSWORD = 10;

    private final StaffJdbc staff;
    private final PasswordEncoder encoder;
    private final ObjectProvider<UserDetailsService> devUsers;

    public StaffService(StaffJdbc staff, PasswordEncoder encoder, ObjectProvider<UserDetailsService> devUsers) {
        this.staff = staff;
        this.encoder = encoder;
        this.devUsers = devUsers;
    }

    @PreAuthorize("hasRole('" + Roles.MANAGER + "')")
    public List<StaffMember> list() {
        return staff.findAll();
    }

    /**
     * @throws InvalidInput   a bad username, a short password or an unknown role
     * @throws DuplicateStaff the username is taken (in the table, or a dev classroom user)
     */
    @Transactional
    @PreAuthorize("hasRole('" + Roles.MANAGER + "')")
    public StaffMember create(String username, String password, String role, String actor) {
        check(username, password, role);
        if (isDevUser(username)) {
            throw new DuplicateStaff(username, null);
        }
        staff.insert(username, encoder.encode(password), role, actor);
        log.info("staff {} ({}) added by {}", username, role, actor);
        return staff.findAll().stream().filter(m -> m.username().equals(username)).findFirst().orElseThrow();
    }

    /**
     * @throws InvalidInput  a manager switching their own login off
     * @throws StaffNotFound no such username in the table
     */
    @Transactional
    @PreAuthorize("hasRole('" + Roles.MANAGER + "')")
    public StaffMember setEnabled(String username, boolean enabled, String actor) {
        if (!enabled && username.equals(actor)) {
            throw new InvalidInput("you cannot switch off your own login");
        }
        if (!staff.setEnabled(username, enabled)) {
            throw new StaffNotFound(username);
        }
        log.info("staff {} {} by {}", username, enabled ? "enabled" : "disabled", actor);
        return staff.findAll().stream().filter(m -> m.username().equals(username)).findFirst().orElseThrow();
    }

    static void check(String username, String password, String role) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            throw new InvalidInput("username must be 3..32 characters: a-z first, then a-z, 0-9, '.', '_' or '-'");
        }
        if (password == null || password.length() < MIN_PASSWORD) {
            throw new InvalidInput("password must be at least " + MIN_PASSWORD + " characters");
        }
        if (!Roles.ALL.contains(role)) {
            throw new InvalidInput("role must be one of " + Roles.ALL);
        }
    }

    private boolean isDevUser(String username) {
        UserDetailsService dev = devUsers.getIfAvailable();
        if (dev == null) {
            return false;
        }
        try {
            dev.loadUserByUsername(username);
            return true;
        } catch (UsernameNotFoundException e) {
            return false;
        }
    }
}
