package io.github.warfolame.moveorder.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.warfolame.moveorder.TestDatabase;
import io.github.warfolame.moveorder.config.Application;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.persistence.MoveOrderJdbc;
import io.github.warfolame.moveorder.persistence.MoveOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The whole app over HTTP against the real PostgreSQL: what Lab 3 proved for
 * {@code register}, now proved for {@code POST}. No transaction of its own.
 * Every call carries a dispatcher's token; {@code AuthFlowTest} does the same with a real login.
 */
@SpringBootTest(classes = Application.class)
@AutoConfigureMockMvc
class MoveOrderApiTest {

    private static final String PATH = "/api/v1/move-orders";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MoveOrderJdbc orders;

    @Autowired
    private MoveOrderRepository rows;

    @Autowired
    private JdbcTemplate jdbc;

    private final MoveOrderNumber number = new MoveOrderNumber("MO-2026-0042");

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(jwt().jwt(token -> token.subject("aliya"))
                .authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER"))));
    }

    @BeforeEach
    void cleanDatabase() {
        TestDatabase.clean(jdbc);
    }

    @Test
    void createdOrderCanBeReadAtItsLocation() throws Exception {
        String location = perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(body("MO-2026-0042", "2-room flat: Abay 10 -> Dostyk 5")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");

        perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.businessKey").value("MO-2026-0042"))
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.title").value("2-room flat: Abay 10 -> Dostyk 5"));
    }

    @Test
    void secondPostOfTheSameKeyIs409AndKeepsOneRow() throws Exception {
        perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body("MO-2026-0042", "Office")))
                .andExpect(status().isCreated());

        perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body("MO-2026-0042", "Again")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));

        assertEquals(1, rows.countByBusinessKey(number.value()));
        assertEquals("Office", orders.findByNumber(number).orElseThrow().title());
    }

    @Test
    void blankTitleIs400AndStoresNothing() throws Exception {
        perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body("MO-2026-0042", " ")))
                .andExpect(status().isBadRequest());

        assertEquals(0, rows.countByBusinessKey(number.value()));
    }

    private static String body(String businessKey, String title) {
        return """
                {"businessKey": "%s", "title": "%s"}
                """.formatted(businessKey, title);
    }
}
