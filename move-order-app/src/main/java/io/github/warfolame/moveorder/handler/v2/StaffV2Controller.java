package io.github.warfolame.moveorder.handler.v2;

import io.github.warfolame.moveorder.config.StaffService;
import io.github.warfolame.moveorder.handler.ErrorBody;
import io.github.warfolame.moveorder.handler.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Who may log in. MANAGER only, on the URL and on the service. */
@RestController
@RequestMapping("/api/v2/staff")
@Tag(name = "v2 · Staff")
@SecurityRequirement(name = OpenApiConfig.BEARER)
@ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
@ApiResponse(responseCode = "403", description = "FORBIDDEN: a DISPATCHER", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
public class StaffV2Controller {

    private final StaffService staff;

    public StaffV2Controller(StaffService staff) {
        this.staff = staff;
    }

    @GetMapping
    @Operation(summary = "Logins stored in the database (the dev classroom users are not here). MANAGER only")
    @ApiResponse(responseCode = "200", description = "The staff, by username")
    public List<StaffResponse> list() {
        return staff.list().stream().map(StaffResponse::from).toList();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a dispatcher or a manager. MANAGER only")
    @ApiResponse(responseCode = "201", description = "Created; the new user can log in now")
    @ApiResponse(responseCode = "400", description = "VALIDATION: username, password (10+) or role",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "409", description = "DUPLICATE: the username is taken",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public StaffResponse create(@Valid @RequestBody CreateStaffRequest request, Authentication user) {
        return StaffResponse.from(staff.create(request.username(), request.password(), request.role(), user.getName()));
    }

    @PostMapping("/{username}/disable")
    @Operation(summary = "Switch a login off; their tokens die within 15 minutes. Not your own. MANAGER only")
    @ApiResponse(responseCode = "200", description = "enabled is false")
    @ApiResponse(responseCode = "400", description = "VALIDATION: your own login",
            content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public StaffResponse disable(@PathVariable String username, Authentication user) {
        return StaffResponse.from(staff.setEnabled(username, false, user.getName()));
    }

    @PostMapping("/{username}/enable")
    @Operation(summary = "Switch a login back on. MANAGER only")
    @ApiResponse(responseCode = "200", description = "enabled is true")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorBody.class)))
    public StaffResponse enable(@PathVariable String username, Authentication user) {
        return StaffResponse.from(staff.setEnabled(username, true, user.getName()));
    }
}
