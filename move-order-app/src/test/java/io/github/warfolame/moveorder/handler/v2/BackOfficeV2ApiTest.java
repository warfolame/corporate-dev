package io.github.warfolame.moveorder.handler.v2;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.warfolame.moveorder.TestDatabase;
import io.github.warfolame.moveorder.config.Application;
import io.github.warfolame.moveorder.domain.CustomerNotifications;
import io.github.warfolame.moveorder.domain.DepositPayments;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The manager's side of API v2: crews, the report and the staff logins. Each locked action is tried
 * by a dispatcher first (403, nothing written), then by a manager.
 */
@SpringBootTest(classes = Application.class)
@AutoConfigureMockMvc
class BackOfficeV2ApiTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Almaty"));

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private DepositPayments payments;

    @MockitoBean
    private CustomerNotifications notifications;

    @BeforeEach
    void cleanDatabase() {
        TestDatabase.clean(jdbc);
    }

    private ResultActions as(String user, String role, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(jwt().jwt(token -> token.subject(user))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private ResultActions dispatcher(MockHttpServletRequestBuilder request) throws Exception {
        return as("aliya", "DISPATCHER", request);
    }

    private ResultActions manager(MockHttpServletRequestBuilder request) throws Exception {
        return as("nurlan", "MANAGER", request);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions login(String username, String password) throws Exception {
        return mvc.perform(json(post("/api/v1/auth/login"),
                "{\"username\": \"" + username + "\", \"password\": \"" + password + "\"}"));
    }

    private String addCrew(String name, int size) throws Exception {
        String body = manager(json(post("/api/v2/crews"),
                "{\"name\": \"" + name + "\", \"size\": " + size + ", \"truck\": \"Hyundai Porter, 3 m\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    // ---------------------------------------------------------------- crews

    @Test
    void onlyAManagerAddsACrew() throws Exception {
        dispatcher(json(post("/api/v2/crews"), "{\"name\": \"Shymbulak\", \"size\": 3, \"truck\": \"Porter\"}"))
                .andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM crew", Integer.class));

        addCrew("Shymbulak", 3);
        manager(json(post("/api/v2/crews"), "{\"name\": \"Shymbulak\", \"size\": 4, \"truck\": \"Isuzu\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
        manager(json(post("/api/v2/crews"), "{\"name\": \"Solo\", \"size\": 1, \"truck\": \"Bike\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theCrewListSaysWhoIsFreeOnADay() throws Exception {
        String crew = addCrew("Shymbulak", 3);
        addCrew("Talgar", 2);
        String order = JsonPath.read(dispatcher(json(post("/api/v2/move-orders"), """
                {"businessKey": "MO-2026-0042", "customerName": "Dana", "customerPhone": "+7 705 555 0177",
                 "fromAddress": "Abay 10", "toAddress": "Dostyk 5", "rooms": 2, "distanceKm": 6, "floor": 1, "elevator": true}
                """)).andReturn().getResponse().getContentAsString(), "$.id");
        dispatcher(post("/api/v2/move-orders/" + order + "/deposit")).andExpect(status().isOk());
        dispatcher(json(post("/api/v2/move-orders/" + order + "/schedule"),
                "{\"crewId\": \"" + crew + "\", \"moveDate\": \"" + TODAY + "\"}")).andExpect(status().isOk());

        dispatcher(get("/api/v2/crews").param("freeOn", TODAY.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Shymbulak')].free").value(false))
                .andExpect(jsonPath("$[?(@.name == 'Talgar')].free").value(true))
                .andExpect(jsonPath("$[?(@.name == 'Talgar')].maxRooms").value(4));
        dispatcher(get("/api/v2/crews").param("freeOn", TODAY.plusDays(1).toString()))
                .andExpect(jsonPath("$[?(@.name == 'Shymbulak')].free").value(true));
    }

    @Test
    void anInactiveCrewCannotBeBooked() throws Exception {
        String crew = addCrew("Shymbulak", 3);
        dispatcher(post("/api/v2/crews/" + crew + "/deactivate")).andExpect(status().isForbidden());

        manager(post("/api/v2/crews/" + crew + "/deactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        String order = JsonPath.read(dispatcher(json(post("/api/v2/move-orders"), """
                {"businessKey": "MO-2026-0042", "customerName": "Dana", "customerPhone": "+7 705 555 0177",
                 "fromAddress": "Abay 10", "toAddress": "Dostyk 5", "rooms": 2, "distanceKm": 6, "floor": 1, "elevator": true}
                """)).andReturn().getResponse().getContentAsString(), "$.id");
        dispatcher(post("/api/v2/move-orders/" + order + "/deposit")).andExpect(status().isOk());

        dispatcher(json(post("/api/v2/move-orders/" + order + "/schedule"),
                "{\"crewId\": \"" + crew + "\", \"moveDate\": \"" + TODAY + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CREW_UNAVAILABLE"));
    }

    // ---------------------------------------------------------------- report

    @Test
    void theReportIsForManagersAndAddsUp() throws Exception {
        dispatcher(get("/api/v2/reports/summary")).andExpect(status().isForbidden());

        for (String key : new String[] {"MO-2026-0042", "MO-2026-0043"}) {
            dispatcher(json(post("/api/v2/move-orders"), """
                    {"businessKey": "%s", "customerName": "Dana", "customerPhone": "+7 705 555 0177",
                     "fromAddress": "Abay 10", "toAddress": "Dostyk 5", "rooms": 3, "distanceKm": 6, "floor": 4, "elevator": false}
                    """.formatted(key))).andExpect(status().isCreated());
        }

        manager(get("/api/v2/reports/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byStatus.REQUESTED").value(2))
                .andExpect(jsonPath("$.byStatus.CANCELLED").value(0))
                .andExpect(jsonPath("$.pipelineKzt").value(2 * 78_900))
                .andExpect(jsonPath("$.completedRevenueKzt").value(0))
                .andExpect(jsonPath("$.depositsAwaiting").value(2))
                .andExpect(jsonPath("$.depositsAwaitingKzt").value(2 * 15_800));
    }

    // ---------------------------------------------------------------- staff

    @Test
    void aManagerAddsALoginThatCanSignIn() throws Exception {
        dispatcher(json(post("/api/v2/staff"), "{\"username\": \"dana\", \"password\": \"correct-horse-battery\", \"role\": \"DISPATCHER\"}"))
                .andExpect(status().isForbidden());
        login("dana", "correct-horse-battery").andExpect(status().isUnauthorized());

        manager(json(post("/api/v2/staff"), "{\"username\": \"dana\", \"password\": \"correct-horse-battery\", \"role\": \"DISPATCHER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("dana"))
                .andExpect(jsonPath("$.createdBy").value("nurlan"))
                .andExpect(jsonPath("$.password").doesNotExist());

        String hash = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username = 'dana'", String.class);
        assertTrue(hash.startsWith("{bcrypt}$2"), "stored as a BCrypt hash, never as the password");
        login("dana", "correct-horse-battery")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value(startsWith("ey")));
        manager(get("/api/v2/staff")).andExpect(jsonPath("$[0].role").value("DISPATCHER"));
    }

    @Test
    void aDisabledLoginCannotSignIn() throws Exception {
        manager(json(post("/api/v2/staff"), "{\"username\": \"dana\", \"password\": \"correct-horse-battery\", \"role\": \"MANAGER\"}"))
                .andExpect(status().isCreated());

        manager(post("/api/v2/staff/dana/disable")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        login("dana", "correct-horse-battery").andExpect(status().isUnauthorized());

        manager(post("/api/v2/staff/dana/enable")).andExpect(status().isOk());
        login("dana", "correct-horse-battery").andExpect(status().isOk());
    }

    @Test
    void staffRulesAreCheckedBeforeAnythingIsStored() throws Exception {
        manager(json(post("/api/v2/staff"), "{\"username\": \"dana\", \"password\": \"short\", \"role\": \"DISPATCHER\"}"))
                .andExpect(status().isBadRequest());
        manager(json(post("/api/v2/staff"), "{\"username\": \"Dana!\", \"password\": \"correct-horse-battery\", \"role\": \"DISPATCHER\"}"))
                .andExpect(status().isBadRequest());
        manager(json(post("/api/v2/staff"), "{\"username\": \"dana\", \"password\": \"correct-horse-battery\", \"role\": \"ADMIN\"}"))
                .andExpect(status().isBadRequest());
        manager(json(post("/api/v2/staff"), "{\"username\": \"aliya\", \"password\": \"correct-horse-battery\", \"role\": \"DISPATCHER\"}"))
                .andExpect(status().isConflict());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM app_user", Integer.class));

        manager(json(post("/api/v2/staff"), "{\"username\": \"dana\", \"password\": \"correct-horse-battery\", \"role\": \"DISPATCHER\"}"))
                .andExpect(status().isCreated());
        manager(json(post("/api/v2/staff"), "{\"username\": \"dana\", \"password\": \"another-long-one\", \"role\": \"MANAGER\"}"))
                .andExpect(status().isConflict());
        manager(post("/api/v2/staff/ghost/disable")).andExpect(status().isNotFound());
        as("dana", "MANAGER", post("/api/v2/staff/dana/disable")).andExpect(status().isBadRequest());
    }
}
