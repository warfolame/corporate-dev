package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.config.MoveOrderService;
import io.github.warfolame.moveorder.config.Roles;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.InvalidInput;
import io.github.warfolame.moveorder.domain.MoveOrderCard;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.domain.MoveOrderSearch;
import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.handler.ErrorBody;
import io.github.warfolame.moveorder.handler.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * API v2 for move orders: the whole life of an order. Every action is a {@code POST} on the order
 * ({@code /deposit}, {@code /schedule}, {@code /start}, {@code /complete}, {@code /cancel}) and answers
 * with the order card as it is now. Who did it is the token's user, never a field of the body.
 */
@RestController
@RequestMapping("/api/v2/move-orders")
@Tag(name = "v2 · Move orders")
@SecurityRequirement(name = OpenApiConfig.BEARER)
@ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: valid token required",
        content = @Content(schema = @Schema(implementation = ErrorBody.class)))
public class OrdersV2Controller {

    private final MoveOrderService service;

    public OrdersV2Controller(MoveOrderService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Register an order with the whole move; the price is quoted and stored with it")
    @ApiResponse(responseCode = "201", description = "Created, status REQUESTED. Location is the card",
            headers = @Header(name = "Location", description = "URL of the new order"))
    @ApiResponse(responseCode = "400", description = "VALIDATION: a field is missing, too long or out of range",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "409", description = "DUPLICATE: this business key exists; the first order stays",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public ResponseEntity<OrderCardResponse> create(@Valid @RequestBody CreateOrderRequest request, Authentication user) {
        MoveOrderCard card = service.register(MoveOrderId.newId(), new MoveOrderNumber(request.businessKey().strip()),
                request.title(), request.details(), user.getName());
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}").buildAndExpand(card.order().id().value()).toUri();
        return ResponseEntity.created(location).body(OrderCardResponse.from(card, isManager(user)));
    }

    @GetMapping
    @Operation(summary = "List orders, newest first: filter by status, search by number, title or customer")
    @ApiResponse(responseCode = "200", description = "One page. Phones are masked in the list")
    @ApiResponse(responseCode = "400", description = "VALIDATION: unknown status, page < 0, size not 1..100",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public PageResponse<OrderSummaryResponse> list(
            @RequestParam(required = false) MoveOrderStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > MoveOrderSearch.MAX_SIZE) {
            throw new InvalidInput("page must be 0 or more and size 1.." + MoveOrderSearch.MAX_SIZE);
        }
        return PageResponse.from(service.search(new MoveOrderSearch(status, q, page, size)), OrderSummaryResponse::from);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One order: customer, move, price, crew and day, what you may do next")
    @ApiResponse(responseCode = "200", description = "Found")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public OrderCardResponse get(@PathVariable UUID id, Authentication user) {
        return OrderCardResponse.from(service.card(new MoveOrderId(id)), isManager(user));
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "What happened to the order, oldest first: who, when, in which request")
    @ApiResponse(responseCode = "200", description = "The history")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public List<EventResponse> history(@PathVariable UUID id) {
        return service.history(new MoveOrderId(id)).stream().map(EventResponse::from).toList();
    }

    @PostMapping("/{id}/deposit")
    @Operation(summary = "The customer paid the deposit (REQUESTED only). Twice is the same as once")
    @ApiResponse(responseCode = "200", description = "depositPaid is true")
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSITION: the order is past REQUESTED",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public OrderCardResponse deposit(@PathVariable UUID id, Authentication user) {
        return OrderCardResponse.from(service.recordDeposit(new MoveOrderId(id), user.getName()), isManager(user));
    }

    @PostMapping(path = "/{id}/schedule", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Book a crew for a day: REQUESTED -> SCHEDULED. Needs the deposit")
    @ApiResponse(responseCode = "200", description = "SCHEDULED, with the booking. The customer is told after the commit")
    @ApiResponse(responseCode = "400", description = "VALIDATION: no crew, no date, or a date in the past",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: no such order or crew",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSITION (not REQUESTED, deposit unpaid),"
            + " CREW_BUSY (the crew has a move that day), CREW_UNAVAILABLE (inactive or too small)",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public OrderCardResponse schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleRequest request,
                                      Authentication user) {
        return OrderCardResponse.from(service.schedule(new MoveOrderId(id), new CrewId(request.crewId()),
                request.moveDate(), user.getName()), isManager(user));
    }

    @PostMapping("/{id}/start")
    @Operation(summary = "The crew started: SCHEDULED -> IN_PROGRESS, not before the booked day")
    @ApiResponse(responseCode = "200", description = "IN_PROGRESS")
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSITION: not SCHEDULED, or the day is still ahead",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public OrderCardResponse start(@PathVariable UUID id, Authentication user) {
        return OrderCardResponse.from(service.start(new MoveOrderId(id), user.getName()), isManager(user));
    }

    @PostMapping("/{id}/complete")
    @Operation(summary = "Settle with the payment provider, then IN_PROGRESS -> COMPLETED. MANAGER only")
    @ApiResponse(responseCode = "200", description = "COMPLETED (or already COMPLETED: no second settlement)")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: a DISPATCHER",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSITION: not IN_PROGRESS; the provider is not called",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "422", description = "DOWNSTREAM_REJECTED: the provider refused; still IN_PROGRESS",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "503", description = "DOWNSTREAM: the provider timed out or answered 429/5xx; still IN_PROGRESS",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public OrderCardResponse complete(@PathVariable UUID id, Authentication user) {
        MoveOrderId orderId = new MoveOrderId(id);
        service.complete(orderId, user.getName());
        return OrderCardResponse.from(service.card(orderId), isManager(user));
    }

    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Call the move off (REQUESTED or SCHEDULED) with a reason; the crew's day is freed")
    @ApiResponse(responseCode = "200", description = "CANCELLED (or already CANCELLED)")
    @ApiResponse(responseCode = "400", description = "VALIDATION: no reason",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSITION: IN_PROGRESS or COMPLETED",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public OrderCardResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request,
                                    Authentication user) {
        return OrderCardResponse.from(service.cancel(new MoveOrderId(id), request.reason(), user.getName()),
                isManager(user));
    }

    static boolean isManager(Authentication user) {
        return user.getAuthorities().stream().anyMatch(a -> ("ROLE_" + Roles.MANAGER).equals(a.getAuthority()));
    }
}
