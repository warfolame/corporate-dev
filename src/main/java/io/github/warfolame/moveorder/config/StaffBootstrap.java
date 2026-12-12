package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.persistence.StaffJdbc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * The first manager of a fresh production database. Somebody has to add the staff, and the API
 * lets only a manager do it. So on start, when {@code app.bootstrap.manager} and
 * {@code app.bootstrap.password} are both set (prod: {@code CSS_BOOTSTRAP_MANAGER},
 * {@code CSS_BOOTSTRAP_PASSWORD}) and {@code app_user} has no enabled manager, that one manager is
 * created. Once a manager exists the values do nothing, so they can be removed from the environment.
 *
 * <p>Half a configuration, or a password shorter than 12 characters, stops the start: better than
 * a server nobody can log in to.
 */
@Component
public class StaffBootstrap implements ApplicationRunner {

    static final int MIN_PASSWORD = 12;

    static final String CREATED_BY = "bootstrap";

    private static final Logger log = LoggerFactory.getLogger(StaffBootstrap.class);

    private final StaffJdbc staff;
    private final PasswordEncoder encoder;
    private final String manager;
    private final String password;

    public StaffBootstrap(StaffJdbc staff, PasswordEncoder encoder,
                          @Value("${app.bootstrap.manager:}") String manager,
                          @Value("${app.bootstrap.password:}") String password) {
        this.staff = staff;
        this.encoder = encoder;
        this.manager = manager == null ? "" : manager.strip();
        this.password = password == null ? "" : password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (manager.isEmpty() && password.isEmpty()) {
            return;
        }
        if (manager.isEmpty() || password.isEmpty()) {
            throw new IllegalStateException("set both app.bootstrap.manager and app.bootstrap.password, or neither");
        }
        if (password.length() < MIN_PASSWORD) {
            throw new IllegalStateException("app.bootstrap.password must be at least " + MIN_PASSWORD + " characters");
        }
        StaffService.check(manager, password, Roles.MANAGER);
        if (staff.countManagers() > 0) {
            log.info("bootstrap manager skipped: a manager already exists");
            return;
        }
        staff.insert(manager, encoder.encode(password), Roles.MANAGER, CREATED_BY);
        log.info("bootstrap manager {} created", manager);
    }
}
