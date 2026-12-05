package io.github.warfolame.moveorder.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Only health and info are exposed, and health tells nothing about the datasource.
 * Both stay open without a token; every other actuator path is a 404: it does not exist.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ActuatorTest {

    @Autowired
    private MockMvc mvc;

    /** Exactly {"status":"UP"}: no components, no details, no probe groups. The same body in the container. */
    @Test
    void healthIsUpAndShowsNoDetails() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\": \"UP\"}", JsonCompareMode.STRICT));
    }

    @Test
    void infoCarriesTheProductName() throws Exception {
        mvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("Move Order Tracker"));
    }

    /**
     * Not exposed ({@code exposure.include: health, info}), so these endpoints do not exist in this
     * process. Since Lab 6 the chain lets GET /actuator/** through, and the answer is the plain 404 of
     * a path we do not serve, the same as in the container. Metrics stay in-process.
     */
    @ParameterizedTest(name = "/actuator/{0} without a token is 404")
    @ValueSource(strings = {"env", "beans", "heapdump", "configprops", "metrics", "loggers", "threaddump"})
    void dangerousEndpointsDoNotExist(String endpoint) throws Exception {
        mvc.perform(get("/actuator/" + endpoint))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    /** Not a matter of role: a manager gets the same 404, never the content. */
    @ParameterizedTest(name = "/actuator/{0} with a manager token is 404")
    @ValueSource(strings = {"env", "beans", "heapdump", "configprops", "metrics"})
    void dangerousEndpointsDoNotExistForAnyRole(String endpoint) throws Exception {
        mvc.perform(get("/actuator/" + endpoint)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MANAGER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    /** The Lab 4 exposure is part of the contract: adding metrics or env here must fail a test. */
    @Test
    void onlyHealthAndInfoAreExposed(@Autowired Environment environment) {
        assertEquals("health, info", environment.getProperty("management.endpoints.web.exposure.include"));
    }

    /** Not a GET, so not the actuator rule: the chain's last row. */
    @Test
    void shutdownIsClosed() throws Exception {
        mvc.perform(post("/actuator/shutdown"))
                .andExpect(status().isUnauthorized());
    }
}
