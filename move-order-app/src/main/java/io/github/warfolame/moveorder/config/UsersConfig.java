package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.persistence.StaffJdbc;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/**
 * Who may log in, and how a password is checked. Only {@code POST /api/v1/auth/login} uses this:
 * every other request is checked by its token, without a password and without a user lookup.
 */
@Configuration
public class UsersConfig {

    /** BCrypt by default; a stored hash carries its algorithm as a prefix: {@code {bcrypt}$2a$10$...}. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * The two classroom users, only on the laptop. {@code User.roles("MANAGER")} stores
     * {@code ROLE_MANAGER}; the password from yaml is encoded here, so the user store
     * holds only BCrypt hashes.
     */
    @Bean
    @Profile("dev")
    public UserDetailsService devUsers(DevUsersProperties dev, PasswordEncoder encoder) {
        InMemoryUserDetailsManager users = new InMemoryUserDetailsManager();
        for (DevUsersProperties.DevUser user : dev.users()) {
            users.createUser(User.withUsername(user.username())
                    .password(encoder.encode(user.password()))
                    .roles(user.role())
                    .build());
        }
        return users;
    }

    @Configuration
    @Profile("dev")
    @EnableConfigurationProperties(DevUsersProperties.class)
    static class DevUsersBinding {
    }

    /**
     * Checks a login against two stores, in this order:
     * <ol>
     *   <li>the dev classroom users (dev profile only, in memory, from yaml);</li>
     *   <li>the staff table {@code app_user} (every profile): people a manager added, and in prod the
     *       first manager from {@code CSS_BOOTSTRAP_MANAGER}.</li>
     * </ol>
     * An unknown name and a wrong password both end as {@code BadCredentialsException}, so the caller
     * cannot tell which names exist; a switched-off login ends as {@code DisabledException}. The
     * advice answers all of them with the same 401.
     */
    @Bean
    public AuthenticationManager authenticationManager(
            ObjectProvider<UserDetailsService> devUsers, StaffJdbc staff, PasswordEncoder encoder) {
        List<AuthenticationProvider> providers = new ArrayList<>();
        UserDetailsService dev = devUsers.getIfAvailable();
        if (dev != null) {
            providers.add(provider(dev, encoder));
        }
        providers.add(provider(new StaffUsers(staff), encoder));
        return new ProviderManager(providers);
    }

    private static DaoAuthenticationProvider provider(UserDetailsService users, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return provider;
    }

    /**
     * The staff table as Spring Security's user store. Not a bean: the dev in-memory users stay the
     * only {@link UserDetailsService} bean, so prod has none.
     */
    static final class StaffUsers implements UserDetailsService {

        private final StaffJdbc staff;

        StaffUsers(StaffJdbc staff) {
            this.staff = staff;
        }

        @Override
        public UserDetails loadUserByUsername(String username) {
            return staff.findLogin(username)
                    .map(login -> User.withUsername(login.username())
                            .password(login.passwordHash())
                            .roles(login.role())
                            .disabled(!login.enabled())
                            .build())
                    .orElseThrow(() -> new UsernameNotFoundException("no such staff member"));
        }
    }
}
