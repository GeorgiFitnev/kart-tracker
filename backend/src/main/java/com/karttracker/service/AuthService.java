package com.karttracker.service;

import com.karttracker.model.Account;
import com.karttracker.model.AuthSession;
import com.karttracker.repository.AccountRepository;
import com.karttracker.repository.AuthSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int SESSION_DAYS = 30;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder(12);

    private final AccountRepository accountRepository;
    private final AuthSessionRepository authSessionRepository;

    @Value("${karttracker.auth.passwordless:true}")
    private boolean passwordless;

    @Value("${karttracker.admin.email:karttraker@gmail.com}")
    private String adminEmail;

    @PostConstruct
    public void warnAboutPasswordlessLogin() {
        if (passwordless) {
            log.warn("TEMPORARY: passwordless login is ON. Anyone typing {} gets administrator rights.",
                    adminEmail);
        }
    }

    @Transactional
    public LoginResult register(String emailInput, String password) {
        String email = normalizeEmail(emailInput);
        validatePassword(password);
        Account account = Account.builder()
                .id(UUID.randomUUID().toString())
                .email(email)
                .passwordHash(PASSWORD_ENCODER.encode(password))
                .createdAt(Instant.now())
                .role(email.equalsIgnoreCase(adminEmail) ? Account.Role.ADMIN : Account.Role.USER)
                .enabled(true)
                .build();
        try {
            accountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyRegisteredException();
        }
        return createSession(account);
    }

    @Transactional
    public LoginResult login(String emailInput, String password) {
        String email = normalizeEmail(emailInput);
        Account account = accountRepository.findByEmail(email).orElseGet(() -> {
            if (passwordless) {
                return accountRepository.save(Account.builder()
                        .id(UUID.randomUUID().toString())
                        .email(email)
                        .passwordHash(null)
                        .createdAt(Instant.now())
                        .role(email.equalsIgnoreCase(adminEmail) ? Account.Role.ADMIN : Account.Role.USER)
                        .enabled(true)
                        .build());
            }
            throw new InvalidCredentialsException();
        });
        if (!account.isEnabled()) {
            throw new InvalidCredentialsException();
        }
        if (!passwordless) {
            if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                    || account.getPasswordHash() == null
                    || !PASSWORD_ENCODER.matches(password, account.getPasswordHash())) {
                throw new InvalidCredentialsException();
            }
        }
        account.setLastLoginAt(Instant.now());
        accountRepository.save(account);
        return createSession(account);
    }

    @Transactional(readOnly = true)
    public Account authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return null;
        return authSessionRepository.findByTokenHashAndExpiresAtAfter(hashToken(rawToken), Instant.now())
                .flatMap(session -> accountRepository.findById(session.getAccountId()))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public java.util.Optional<Account> findById(String id) {
        if (id == null) return java.util.Optional.empty();
        return accountRepository.findById(id);
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        authSessionRepository.findByTokenHashAndExpiresAtAfter(hashToken(rawToken), Instant.now())
                .ifPresent(authSessionRepository::delete);
    }

    private LoginResult createSession(Account account) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = Instant.now();
        authSessionRepository.save(AuthSession.builder()
                .id(UUID.randomUUID().toString())
                .accountId(account.getId())
                .tokenHash(hashToken(token))
                .createdAt(now)
                .expiresAt(now.plus(SESSION_DAYS, ChronoUnit.DAYS))
                .build());
        return new LoginResult(account, token, SESSION_DAYS);
    }

    private static String normalizeEmail(String input) {
        if (input == null) throw new IllegalArgumentException("Email is required");
        String email = input.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 254 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Enter a valid email address");
        }
        return email;
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                    "Password must be at least 12 characters and no more than 72 UTF-8 bytes");
        }
    }

    private static String hashToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    public record LoginResult(Account account, String token, int expiresInDays) {}

    public static class EmailAlreadyRegisteredException extends RuntimeException {}
    public static class InvalidCredentialsException extends RuntimeException {}
}
