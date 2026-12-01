package com.triphuddle.api.user.controller;

import com.triphuddle.common.controller.BaseJpaController;
import com.triphuddle.common.dto.Paginated;
import com.triphuddle.common.filter.PaginationFilter;
import com.triphuddle.common.service.BaseJpaService;
import com.triphuddle.api.user.dto.ForgotPasswordRequest;
import com.triphuddle.api.user.dto.RegisterRequest;
import com.triphuddle.api.user.dto.UpdateUserRequest;
import com.triphuddle.api.user.dto.UserResponse;
import com.triphuddle.api.user.dto.VerifyEmailRequest;
import com.triphuddle.api.user.dto.UserSummaryResponse;
import com.triphuddle.api.user.entity.User;
import com.triphuddle.api.user.service.PasswordResetService;
import com.triphuddle.api.user.service.UserService;
import com.triphuddle.common.security.PublicEndpoint;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for users under {@code /api/v1/users}, including registration and email verification.
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users")
public class UserController extends BaseJpaController<User, RegisterRequest, UpdateUserRequest, UserResponse> {

    private final UserService userService;
    private final PasswordResetService passwordResetService;

    @Override
    protected BaseJpaService<User, RegisterRequest, UpdateUserRequest, UserResponse> getService() {
        return userService;
    }

    /**
     * Email a password reset link to the signed-in user.
     *
     * @param jwt the token of the signed-in user
     * @return an empty response
     */
    @PostMapping("/reset-password")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> resetPassword(@AuthenticationPrincipal Jwt jwt) {
        userService.resetPassword(jwt.getClaimAsString("email"));
        return ResponseEntity.ok().build();
    }

    /**
     * Email a password reset link to an address, from the signed-out "forgot password" form.
     * Always accepted, so the answer never tells whether the address has an account.
     *
     * @param request the address
     * @param httpRequest the request, for the caller's IP address
     * @return an empty 202 response
     */
    @PostMapping("/forgot-password")
    @PublicEndpoint("the caller is signed out; the link only goes to the account's own address")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request,
                                               HttpServletRequest httpRequest) {
        passwordResetService.requestReset(request.getEmail(), clientIp(httpRequest));
        return ResponseEntity.accepted().build();
    }

    /**
     * Get the names and profile pictures of up to 100 users, so clients can show members and authors in one call.
     * Deleted, disabled and unknown users are left out.
     *
     * @param ids the IDs of the users
     * @return the users found, in the order asked
     */
    @GetMapping("/batch")
    @PreAuthorize("@UserPolicy.canGetSummaries(authentication)")
    public ResponseEntity<List<UserSummaryResponse>> getSummaries(@RequestParam List<UUID> ids) {
        return ResponseEntity.ok(userService.findSummaries(ids));
    }

    /**
     * Verify an email address from the app's page that the verification email links to.
     *
     * @param request the token from the link
     * @return an empty 204 response; 404 if the token is unknown or was already used
     */
    @PostMapping("/verify-email")
    @PublicEndpoint("the single-use token in the link is the credential")
    public ResponseEntity<Void> verifyEmailFromApp(@Valid @RequestBody VerifyEmailRequest request) {
        userService.verifyEmail(request.getToken());
        return ResponseEntity.noContent().build();
    }

    /**
     * Verify an email address from a link sent before the links opened the app; kept until those links are gone.
     *
     * @param token the email verification token
     * @return a small HTML page confirming the verification
     */
    @GetMapping(value = "/verify-email", produces = MediaType.TEXT_HTML_VALUE)
    @PublicEndpoint("the single-use token in the link is the credential")
    public ResponseEntity<String> verifyEmail(@RequestParam UUID token) {
        userService.verifyEmail(token);
        return ResponseEntity.ok("""
                <html><body style="font-family:sans-serif;text-align:center;padding:60px">
                  <h2>✅ Email verified!</h2>
                  <p>Your email address has been confirmed. You can close this tab.</p>
                </body></html>
                """);
    }

    /**
     * Register the signed-in Firebase account as a platform user.
     *
     * @param jwt the token of the signed-in Firebase account
     * @param registerRequest the details of the new user
     * @return the response object containing the registered user
     */
    @PostMapping("/register")
    // Any Firebase-signed-in caller: the platform user, and so the userId claim, doesn't exist yet.
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<UserResponse> register(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RegisterRequest registerRequest) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.register(jwt, registerRequest));
    }

    /**
     * Not supported: users are created through {@code /register}.
     *
     * @param registerRequest ignored
     * @return a 405 Method Not Allowed response
     */
    @Override
    public ResponseEntity<UserResponse> create(@RequestBody RegisterRequest registerRequest) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).build();
    }

    @Override
    @GetMapping("/{id}")
    @PreAuthorize("@UserPolicy.canGetById(authentication, #id)")
    public ResponseEntity<UserResponse> getById(@PathVariable UUID id) {
        return super.getById(id);
    }

    @Override
    @GetMapping
    @PreAuthorize("@UserPolicy.canGetAll(authentication)")
    public ResponseEntity<Paginated<UserResponse>> getAll(@Valid @ModelAttribute PaginationFilter filter) {
        return super.getAll(filter);
    }

    @Override
    @PutMapping
    @PreAuthorize("@UserPolicy.canUpdate(authentication, #updateUserRequest)")
    public ResponseEntity<UserResponse> update(@Valid @RequestBody UpdateUserRequest updateUserRequest) {
        return super.update(updateUserRequest);
    }

    @Override
    @DeleteMapping("/{id}/disable")
    @PreAuthorize("@UserPolicy.canDisable(authentication)")
    public ResponseEntity<UserResponse> disable(@PathVariable UUID id) {
        return super.disable(id);
    }

    @Override
    @DeleteMapping("/{id}")
    @PreAuthorize("@UserPolicy.canDelete(authentication, #id)")
    public ResponseEntity<UserResponse> delete(@PathVariable UUID id) {
        return super.delete(id);
    }

    // The gateway appends the address it was called from to X-Forwarded-For, so the last entry is the one a
    // caller cannot forge; without the header (a direct call), the socket's address.
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return request.getRemoteAddr();
        }
        String[] hops = forwarded.split(",");
        return hops[hops.length - 1].trim();
    }
}
