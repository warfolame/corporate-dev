package io.github.warfolame.moveorder.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.warfolame.moveorder.persistence.StaffJdbc;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Prod has no classroom users: the first manager comes from two environment variables, once.
 * Both or neither; a short password stops the start instead of shipping a weak first login.
 */
class StaffBootstrapTest {

    private final StaffJdbc staff = mock(StaffJdbc.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private void run(String manager, String password) {
        new StaffBootstrap(staff, encoder, manager, password).run(new DefaultApplicationArguments());
    }

    @Test
    void theFirstManagerIsCreatedWithAHash() {
        run("aruzhan", "a-long-first-password");

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(staff).insert(eq("aruzhan"), hash.capture(), eq(Roles.MANAGER), eq("bootstrap"));
        assertTrue(encoder.matches("a-long-first-password", hash.getValue()));
    }

    @Test
    void nothingHappensOnceAManagerExists() {
        when(staff.countManagers()).thenReturn(1L);

        run("aruzhan", "a-long-first-password");

        verify(staff, never()).insert(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void neitherValueMeansNoBootstrap() {
        run("", "");

        verify(staff, never()).countManagers();
    }

    @Test
    void oneValueWithoutTheOtherStopsTheStart() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> run("aruzhan", ""));
        assertEquals("set both app.bootstrap.manager and app.bootstrap.password, or neither", e.getMessage());
    }

    @Test
    void aShortPasswordStopsTheStart() {
        assertThrows(IllegalStateException.class, () -> run("aruzhan", "short-pass"));
        verify(staff, never()).insert(any(), any(), any(), any());
    }
}
