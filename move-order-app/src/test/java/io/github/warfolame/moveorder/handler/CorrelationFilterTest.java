package io.github.warfolame.moveorder.handler;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.warfolame.moveorder.config.Application;
import io.github.warfolame.moveorder.config.MoveOrderService;
import io.github.warfolame.moveorder.config.SecurityConfig;
import io.github.warfolame.moveorder.domain.DownstreamRejected;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.MoveOrder;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * One correlation id per request, chosen by {@link CorrelationFilter} before Spring Security, and the
 * same value in the response header and in every error body: 400, 401, 403, 404, 422 and 503.
 * Web slice with the real filter chain; the service is a mock, so no database and no provider.
 */
@WebMvcTest(MoveOrderController.class)
@ContextConfiguration(classes = Application.class)
@Import({CorrelationFilter.class, SecurityConfig.class})
class CorrelationFilterTest {

    private static final String PATH = "/api/v1/move-orders";
    private static final String HEADER = "X-Correlation-Id";

    private static final RequestPostProcessor DISPATCHER = jwt().jwt(t -> t.subject("aliya"))
            .authorities(new SimpleGrantedAuthority("ROLE_DISPATCHER"));
    private static final RequestPostProcessor MANAGER = jwt().jwt(t -> t.subject("nurlan"))
            .authorities(new SimpleGrantedAuthority("ROLE_MANAGER"));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MoveOrderService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private final MoveOrderId id = MoveOrderId.newId();

    private MockHttpServletRequestBuilder complete() {
        return post(PATH + "/" + id.value() + "/complete");
    }

    private static String bodyId(MockHttpServletResponse response) throws Exception {
        return JsonPath.read(response.getContentAsString(), "$.correlationId");
    }

    private static void assertUuid(String value) {
        assertEquals(value, UUID.fromString(value).toString());
    }

    // ---- the caller's id

    @Test
    void aCleanHeaderComesBackOnASuccess() throws Exception {
        when(service.register(any(), any(), anyString(), anyString())).thenAnswer(call -> MoveOrder.requested(
                call.getArgument(0), call.getArgument(1), call.getArgument(2)));

        mvc.perform(post(PATH).with(DISPATCHER).header(HEADER, "move-4421")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\": \"MO-2026-0042\", \"title\": \"Office\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HEADER, "move-4421"));
    }

    @Test
    void aCleanHeaderIsTheIdOfA400() throws Exception {
        mvc.perform(post(PATH).with(DISPATCHER).header(HEADER, "move-4421")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\": \"MO-2026-0042\", \"title\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HEADER, "move-4421"))
                .andExpect(jsonPath("$.correlationId").value("move-4421"));
    }

    // ---- no usable id: one new UUID, the same in the header and in the body

    @Test
    void noHeaderGetsOneUuidInTheHeaderAndTheBody() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(PATH + "/not-a-uuid").with(DISPATCHER))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse();

        String sent = response.getHeader(HEADER);
        assertUuid(sent);
        assertEquals(sent, bodyId(response));
    }

    @Test
    void aHeaderOf65CharactersIsReplaced() throws Exception {
        String tooLong = "m".repeat(65);

        MockHttpServletResponse response = mvc.perform(get(PATH + "/not-a-uuid").with(DISPATCHER)
                        .header(HEADER, tooLong))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse();

        String sent = response.getHeader(HEADER);
        assertNotEquals(tooLong, sent);
        assertUuid(sent);
        assertEquals(sent, bodyId(response));
    }

    @Test
    void aHeaderOf64CharactersIsKept() throws Exception {
        String longest = "m".repeat(64);

        mvc.perform(get(PATH + "/not-a-uuid").with(DISPATCHER).header(HEADER, longest))
                .andExpect(header().string(HEADER, longest))
                .andExpect(jsonPath("$.correlationId").value(longest));
    }

    @Test
    void aHeaderWithASpaceIsReplaced() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(PATH + "/not-a-uuid").with(DISPATCHER)
                        .header(HEADER, "move 4421"))
                .andReturn().getResponse();

        assertUuid(response.getHeader(HEADER));
        assertEquals(response.getHeader(HEADER), bodyId(response));
    }

    @Test
    void aBlankHeaderIsReplaced() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(PATH + "/not-a-uuid").with(DISPATCHER)
                        .header(HEADER, "   "))
                .andReturn().getResponse();

        assertUuid(response.getHeader(HEADER));
        assertEquals(response.getHeader(HEADER), bodyId(response));
    }

    // ---- Lab 5's 401 and 403 are written in the security filters: they use this id, not a second one

    @Test
    void a401UsesTheCallersId() throws Exception {
        mvc.perform(get(PATH + "/" + id.value()).header(HEADER, "move-4421"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HEADER, "move-4421"))
                .andExpect(jsonPath("$.correlationId").value("move-4421"));
    }

    @Test
    void a401WithoutAHeaderUsesTheFiltersUuidOnce() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(PATH + "/" + id.value()))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse();

        assertUuid(response.getHeader(HEADER));
        assertEquals(response.getHeader(HEADER), bodyId(response));
        assertEquals(1, response.getHeaders(HEADER).size());
    }

    @Test
    void a403UsesTheSameId() throws Exception {
        mvc.perform(complete().with(DISPATCHER).header(HEADER, "move-4421"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HEADER, "move-4421"))
                .andExpect(jsonPath("$.correlationId").value("move-4421"));
    }

    // ---- the provider's failures on the required call

    @Test
    void unavailableIs503Downstream() throws Exception {
        when(service.complete(id, "nurlan")).thenThrow(new DownstreamUnavailable("downstream timeout"));

        mvc.perform(complete().with(MANAGER).header(HEADER, "move-4421"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(HEADER, "move-4421"))
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.message").value("downstream unavailable"))
                .andExpect(jsonPath("$.correlationId").value("move-4421"))
                .andExpect(jsonPath("$.*", hasSize(3)));
    }

    @Test
    void rejectedIs422DownstreamRejected() throws Exception {
        when(service.complete(id, "nurlan")).thenThrow(new DownstreamRejected("downstream 400"));

        mvc.perform(complete().with(MANAGER).header(HEADER, "move-4421"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM_REJECTED"))
                .andExpect(jsonPath("$.message").value("downstream rejected the request"))
                .andExpect(jsonPath("$.correlationId").value("move-4421"))
                .andExpect(jsonPath("$.*", hasSize(3)));
    }

    // ---- the MDC belongs to one request

    @Test
    void theMdcIsEmptyAfterTheRequest() throws Exception {
        mvc.perform(get(PATH + "/" + id.value()).header(HEADER, "move-4421"));

        assertNull(MDC.get(CorrelationFilter.MDC_KEY));
    }

    @Test
    void outsideARequestTheReaderSaysMissing() {
        assertEquals("missing", CorrelationFilter.current());
    }

    @Test
    void cleanKeepsAUsableIdAndReplacesTheRest() {
        assertEquals("move-4421", CorrelationFilter.clean("move-4421"));
        assertUuid(CorrelationFilter.clean(null));
        assertUuid(CorrelationFilter.clean(""));
        assertUuid(CorrelationFilter.clean("move\n4421"));
        assertUuid(CorrelationFilter.clean("move\t4421"));
        assertUuid(CorrelationFilter.clean("m".repeat(65)));
    }
}
