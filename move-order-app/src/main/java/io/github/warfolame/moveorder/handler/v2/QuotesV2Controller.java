package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.config.MoveOrderService;
import io.github.warfolame.moveorder.handler.ErrorBody;
import io.github.warfolame.moveorder.handler.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a move would cost, before there is an order. A POST because it takes a body, but it stores
 * nothing and changes nothing: the same body always gives the same price.
 */
@RestController
@RequestMapping("/api/v2/quotes")
@Tag(name = "v2 · Quotes")
@SecurityRequirement(name = OpenApiConfig.BEARER)
public class QuotesV2Controller {

    private final MoveOrderService service;

    public QuotesV2Controller(MoveOrderService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Price a move from rooms, distance, floor and elevator")
    @ApiResponse(responseCode = "200", description = "The lines, the total and the deposit, in KZT")
    @ApiResponse(responseCode = "400", description = "VALIDATION: a number is missing or out of range",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public QuoteResponse quote(@Valid @RequestBody QuoteRequest request) {
        return QuoteResponse.from(service.quote(request.rooms(), request.distanceKm(), request.floor(), request.elevator()));
    }
}
