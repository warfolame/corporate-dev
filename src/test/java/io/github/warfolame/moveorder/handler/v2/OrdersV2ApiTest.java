package io.github.warfolame.moveorder.handler.v2;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.warfolame.moveorder.TestDatabase;
import io.github.warfolame.moveorder.config.Application;
import io.github.warfolame.moveorder.domain.Crew;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.CustomerNotifications;
import io.github.warfolame.moveorder.domain.DepositPayments;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.persistence.CrewJdbc;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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
 * API v2 over HTTP against the real PostgreSQL: one order from the phone call to the settled money.
 * The payment provider and the SMS gateway are mocked ports; their sockets are tested elsewhere.
 */
@SpringBootTest(classes = Application.class)
@AutoConfigureMockMvc
class OrdersV2ApiTest {

    private static final String PATH = "/api/v2/move-orders";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Almaty"));

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CrewJdbc crews;

    @MockitoBean
    private DepositPayments payments;

    @MockitoBean
    private CustomerNotifications notifications;

    private final Crew alatau = new Crew(CrewId.newId(), "Alatau", 3, "GAZelle Next, 4 m", true);
    private final Crew medeu = new Crew(CrewId.newId(), "Medeu", 2, "Ford Transit, 3 m", true);

    @BeforeEach
    void cleanDatabase() {
        TestDatabase.clean(jdbc);
        crews.insert(alatau);
        crews.insert(medeu);
    }

    // ---------------------------------------------------------------- helpers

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

    private static String order(String key, String name, int rooms) {
        return """
                {"businessKey": "%s", "customerName": "%s", "customerPhone": "+7 701 555 0101",
                 "fromAddress": "Abay 10", "toAddress": "Dostyk 5",
                 "rooms": %d, "distanceKm": 6, "floor": 4, "elevator": false}
                """.formatted(key, name, rooms);
    }

    private String create(String key, int rooms) throws Exception {
        String body = dispatcher(json(post(PATH), order(key, "Aigerim Sadykova", rooms)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private static String schedule(Crew crew, LocalDate day) {
        return "{\"crewId\": \"" + crew.id().value() + "\", \"moveDate\": \"" + day + "\"}";
    }

    private String createPaidAndScheduled(String key, Crew crew, LocalDate day) throws Exception {
        String id = create(key, 3);
        dispatcher(post(PATH + "/" + id + "/deposit")).andExpect(status().isOk());
        dispatcher(json(post(PATH + "/" + id + "/schedule"), schedule(crew, day))).andExpect(status().isOk());
        return id;
    }

    // ---------------------------------------------------------------- create, read, list

    @Test
    void createdOrderHasItsPriceAndItsLocation() throws Exception {
        dispatcher(json(post(PATH), order("MO-2026-0042", "Aigerim Sadykova", 3)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString(PATH + "/")))
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.title").value("3-room: Abay 10 -> Dostyk 5"))
                .andExpect(jsonPath("$.price.totalKzt").value(78_900))
                .andExpect(jsonPath("$.price.depositKzt").value(15_800))
                .andExpect(jsonPath("$.depositPaid").value(false))
                .andExpect(jsonPath("$.customer.phone").value("+7 701 555 0101"))
                .andExpect(jsonPath("$.actions[0]").value("DEPOSIT"))
                .andExpect(jsonPath("$.actions[1]").value("CANCEL"));
    }

    @Test
    void theSameBusinessKeyTwiceIsOneOrderAnd409() throws Exception {
        create("MO-2026-0042", 3);

        dispatcher(json(post(PATH), order("MO-2026-0042", "Someone Else", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));

        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM move_order", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM move_order_event", Integer.class));
    }

    @Test
    void aBodyThatIsNotAnOrderIs400AndStoresNothing() throws Exception {
        String bad = order("MO-2026-0042", "Aigerim", 3).replace("+7 701 555 0101", "call me").replace("\"rooms\": 3", "\"rooms\": 11");

        dispatcher(json(post(PATH), bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("customerPhone must be a phone number")))
                .andExpect(jsonPath("$.message").value(containsString("rooms must be less than or equal to 10")));

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM move_order", Integer.class));
    }

    @Test
    void theListMasksPhonesFiltersAndSearches() throws Exception {
        create("MO-2026-0042", 3);
        String other = create("MO-2026-0043", 2);
        dispatcher(json(post(PATH + "/" + other + "/cancel"), "{\"reason\": \"customer moved the date\"}"))
                .andExpect(status().isOk());

        dispatcher(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].customerPhone").value("+7 7** *** **01"));
        dispatcher(get(PATH).param("status", "CANCELLED"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].businessKey").value("MO-2026-0043"));
        dispatcher(get(PATH).param("q", "0042"))
                .andExpect(jsonPath("$.total").value(1));
        dispatcher(get(PATH).param("q", "100%_"))
                .andExpect(jsonPath("$.total").value(0));
        dispatcher(get(PATH).param("size", "0")).andExpect(status().isBadRequest());
        dispatcher(get(PATH).param("status", "LOST")).andExpect(status().isBadRequest());
    }

    @Test
    void unknownAndMalformedIds() throws Exception {
        dispatcher(get(PATH + "/5eed0099-2026-4000-8000-000000000099"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        dispatcher(get(PATH + "/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("id must be a UUID"));
    }

    @Test
    void aQuoteNeedsNoOrder() throws Exception {
        dispatcher(json(post("/api/v2/quotes"), "{\"rooms\": 3, \"distanceKm\": 6, \"floor\": 4, \"elevator\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalKzt").value(78_900))
                .andExpect(jsonPath("$.lines.length()").value(4));
        dispatcher(json(post("/api/v2/quotes"), "{\"rooms\": 0, \"distanceKm\": 6, \"floor\": 4, \"elevator\": false}"))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- the lifecycle

    @Test
    void fromThePhoneCallToTheSettledMoney() throws Exception {
        String id = create("MO-2026-0042", 3);
        String one = PATH + "/" + id;

        dispatcher(json(post(one + "/schedule"), schedule(alatau, TODAY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        dispatcher(post(one + "/deposit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depositPaid").value(true))
                .andExpect(jsonPath("$.actions[0]").value("SCHEDULE"));

        mvc.perform(json(post(one + "/schedule"), schedule(alatau, TODAY)).header("X-Correlation-Id", "call-77")
                        .with(jwt().jwt(token -> token.subject("aliya"))
                                .authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.booking.crewName").value("Alatau"))
                .andExpect(jsonPath("$.booking.moveDate").value(TODAY.toString()));

        dispatcher(post(one + "/start")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.actions.length()").value(0));

        dispatcher(post(one + "/complete")).andExpect(status().isForbidden());
        verify(payments, never()).settle(any());

        manager(get(one)).andExpect(jsonPath("$.actions[0]").value("COMPLETE"));
        manager(post(one + "/complete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.actions.length()").value(0));
        verify(payments).settle(new MoveOrderNumber("MO-2026-0042"));

        String history = dispatcher(get(one + "/history")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(List.of("CREATED", "DEPOSIT_PAID", "SCHEDULED", "STARTED", "COMPLETED"), JsonPath.read(history, "$[*].type"));
        assertEquals(List.of("aliya", "aliya", "aliya", "aliya", "nurlan"), JsonPath.read(history, "$[*].actor"));
        assertEquals("call-77", JsonPath.read(history, "$[2].correlationId"), "the caller's id is in the history row");
    }

    @Test
    void aDepositIsRecordedOnce() throws Exception {
        String id = create("MO-2026-0042", 3);

        dispatcher(post(PATH + "/" + id + "/deposit")).andExpect(status().isOk());
        dispatcher(post(PATH + "/" + id + "/deposit")).andExpect(status().isOk());

        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM move_order_event WHERE type = 'DEPOSIT_PAID'", Integer.class));
    }

    @Test
    void aProviderTimeoutKeepsTheOrderInProgress() throws Exception {
        String id = createPaidAndScheduled("MO-2026-0042", alatau, TODAY);
        dispatcher(post(PATH + "/" + id + "/start")).andExpect(status().isOk());
        doThrow(new DownstreamUnavailable("downstream timeout")).when(payments).settle(any());

        manager(post(PATH + "/" + id + "/complete"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"));

        manager(get(PATH + "/" + id)).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM move_order_event WHERE type = 'COMPLETED'", Integer.class));
    }

    // ---------------------------------------------------------------- crews and days

    @Test
    void oneCrewOneMovePerDay() throws Exception {
        createPaidAndScheduled("MO-2026-0042", alatau, TODAY);
        String second = create("MO-2026-0043", 3);
        dispatcher(post(PATH + "/" + second + "/deposit")).andExpect(status().isOk());

        dispatcher(json(post(PATH + "/" + second + "/schedule"), schedule(alatau, TODAY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CREW_BUSY"));
        dispatcher(get(PATH + "/" + second)).andExpect(jsonPath("$.status").value("REQUESTED"));

        dispatcher(json(post(PATH + "/" + second + "/schedule"), schedule(alatau, TODAY.plusDays(1))))
                .andExpect(status().isOk());
    }

    @Test
    void aCrewTooSmallForTheMoveIs409() throws Exception {
        String id = create("MO-2026-0042", 5);
        dispatcher(post(PATH + "/" + id + "/deposit")).andExpect(status().isOk());

        dispatcher(json(post(PATH + "/" + id + "/schedule"), schedule(medeu, TODAY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CREW_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("crew Medeu (2 movers) takes at most 4 rooms, the move has 5"));
    }

    @Test
    void aDayInThePastOrAnUnknownCrewIsRejected() throws Exception {
        String id = create("MO-2026-0042", 3);
        dispatcher(post(PATH + "/" + id + "/deposit")).andExpect(status().isOk());

        dispatcher(json(post(PATH + "/" + id + "/schedule"), schedule(alatau, TODAY.minusDays(1))))
                .andExpect(status().isBadRequest());
        dispatcher(json(post(PATH + "/" + id + "/schedule"),
                schedule(new Crew(CrewId.newId(), "Ghost", 3, "none", true), TODAY)))
                .andExpect(status().isNotFound());
    }

    @Test
    void aMoveCannotStartBeforeItsDay() throws Exception {
        String id = createPaidAndScheduled("MO-2026-0042", alatau, TODAY.plusDays(2));

        dispatcher(post(PATH + "/" + id + "/start"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(endsWith("it cannot start before that day")));
    }

    // ---------------------------------------------------------------- cancel

    @Test
    void cancellingFreesTheCrewsDay() throws Exception {
        String first = createPaidAndScheduled("MO-2026-0042", alatau, TODAY);

        dispatcher(json(post(PATH + "/" + first + "/cancel"), "{\"reason\": \"customer moved the date to spring\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("customer moved the date to spring"))
                .andExpect(jsonPath("$.booking").doesNotExist());

        createPaidAndScheduled("MO-2026-0043", alatau, TODAY);
    }

    @Test
    void cancelNeedsAReasonAndAnOpenOrder() throws Exception {
        String id = createPaidAndScheduled("MO-2026-0042", alatau, TODAY);

        dispatcher(json(post(PATH + "/" + id + "/cancel"), "{\"reason\": \" \"}"))
                .andExpect(status().isBadRequest());

        dispatcher(post(PATH + "/" + id + "/start")).andExpect(status().isOk());
        dispatcher(json(post(PATH + "/" + id + "/cancel"), "{\"reason\": \"too late\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    // ---------------------------------------------------------------- v1 is still there

    @Test
    void v1AnswersWithDeprecationHeadersAndV2DoesNot() throws Exception {
        String id = create("MO-2026-0042", 3);

        dispatcher(get("/api/v1/move-orders/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(header().string("Deprecation", "@1797033600"))
                .andExpect(header().string("Sunset", "Tue, 01 Jun 2027 00:00:00 GMT"))
                .andExpect(header().string("Link", "</api/v2/move-orders>; rel=\"successor-version\""));
        dispatcher(get(PATH + "/" + id)).andExpect(header().doesNotExist("Deprecation"));
    }
}
