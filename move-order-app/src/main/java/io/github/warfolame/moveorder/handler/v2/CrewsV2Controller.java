package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.config.CrewService;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.handler.ErrorBody;
import io.github.warfolame.moveorder.handler.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The crews: everybody reads, a manager adds one or takes one off the road. */
@RestController
@RequestMapping("/api/v2/crews")
@Tag(name = "v2 · Crews")
@SecurityRequirement(name = OpenApiConfig.BEARER)
@ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
        content = @Content(schema = @Schema(implementation = ErrorBody.class)))
public class CrewsV2Controller {

    private final CrewService crews;

    public CrewsV2Controller(CrewService crews) {
        this.crews = crews;
    }

    @GetMapping
    @Operation(summary = "All crews by name; with ?freeOn=2026-12-20 also whether each is free that day")
    @ApiResponse(responseCode = "200", description = "The crews")
    public List<CrewResponse> list(@RequestParam(required = false) LocalDate freeOn) {
        return crews.list(freeOn).stream().map(CrewResponse::from).toList();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a crew. MANAGER only")
    @ApiResponse(responseCode = "201", description = "Created, active")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: a DISPATCHER",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "409", description = "DUPLICATE: a crew has this name",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public CrewResponse create(@Valid @RequestBody CreateCrewRequest request, Authentication user) {
        return CrewResponse.from(crews.create(request.name(), request.size(), request.truck(), user.getName()), null);
    }

    @PostMapping("/{id}/deactivate")
    @Operation(summary = "Take a crew off the road: it keeps its bookings, gets no new ones. MANAGER only")
    @ApiResponse(responseCode = "200", description = "active is false")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public CrewResponse deactivate(@PathVariable UUID id, Authentication user) {
        return CrewResponse.from(crews.setActive(new CrewId(id), false, user.getName()), null);
    }

    @PostMapping("/{id}/activate")
    @Operation(summary = "Put a crew back on the road. MANAGER only")
    @ApiResponse(responseCode = "200", description = "active is true")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public CrewResponse activate(@PathVariable UUID id, Authentication user) {
        return CrewResponse.from(crews.setActive(new CrewId(id), true, user.getName()), null);
    }
}
