package com.karttracker.controller;

import com.karttracker.config.AuthFilter;
import com.karttracker.model.Account;
import com.karttracker.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<?> register(
            @RequestBody Credentials request, HttpServletRequest httpRequest) {
        try {
            return loginResponse(authService.register(request.email(), request.password()), httpRequest);
        } catch (AuthService.EmailAlreadyRegisteredException e) {
            return ResponseEntity.status(409).body(Map.of("error", "An account with that email already exists"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody Credentials request, HttpServletRequest httpRequest) {
        try {
            return loginResponse(authService.login(request.email(), request.password()), httpRequest);
        } catch (AuthService.InvalidCredentialsException e) {
            return ResponseEntity.status(401).body(Map.of("error", "Email or password is incorrect"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/me")
    public AccountDto me(HttpServletRequest request) {
        return new AccountDto(
                (String) request.getAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE),
                (String) request.getAttribute("authenticatedEmail"),
                authService.findById((String) request.getAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE))
                        .map(Account::getRole).map(Enum::name).orElse("USER"),
                authService.findById((String) request.getAttribute(AuthFilter.ACCOUNT_ID_ATTRIBUTE))
                        .map(Account::getLastLoginAt).orElse(null));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        authService.logout((String) request.getAttribute("authToken"));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, sessionCookie("", request, Duration.ZERO).toString())
                .build();
    }

    private ResponseEntity<AccountDto> loginResponse(
            AuthService.LoginResult result, HttpServletRequest request) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, sessionCookie(
                        result.token(), request, Duration.ofDays(result.expiresInDays())).toString())
                .body(new AccountDto(result.account().getId(), result.account().getEmail(),
                        result.account().getRole() == null ? "USER" : result.account().getRole().name(),
                        result.account().getLastLoginAt()));
    }

    private ResponseCookie sessionCookie(String token, HttpServletRequest request, Duration maxAge) {
        boolean secure = request.isSecure()
                || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
        return ResponseCookie.from(AuthFilter.COOKIE_NAME, token)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path("/api")
                .maxAge(maxAge)
                .build();
    }

    public record Credentials(String email, String password) {}
    public record AccountDto(String id, String email, String role, java.time.Instant lastLoginAt) {}
}
