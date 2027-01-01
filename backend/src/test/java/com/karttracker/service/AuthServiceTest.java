package com.karttracker.service;

import com.karttracker.model.Account;
import com.karttracker.model.AuthSession;
import com.karttracker.repository.AccountRepository;
import com.karttracker.repository.AuthSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AuthSessionRepository authSessionRepository;

    @InjectMocks
    private AuthService authService;

    @Test
    void registrationNormalizesEmailAndStoresOnlyPasswordHashAndTokenHash() {
        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AuthService.LoginResult result = authService.register(" Driver@Example.com ", "correct-horse-42");

        ArgumentCaptor<Account> accountCaptor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).saveAndFlush(accountCaptor.capture());
        Account storedAccount = accountCaptor.getValue();
        assertEquals("driver@example.com", storedAccount.getEmail());
        assertEquals(Account.Role.USER, storedAccount.getRole());
        assertNotEquals("correct-horse-42", storedAccount.getPasswordHash());
        assertTrue(new BCryptPasswordEncoder(12).matches("correct-horse-42", storedAccount.getPasswordHash()));

        ArgumentCaptor<AuthSession> sessionCaptor = ArgumentCaptor.forClass(AuthSession.class);
        verify(authSessionRepository).save(sessionCaptor.capture());
        assertNotEquals(result.token(), sessionCaptor.getValue().getTokenHash());
        assertEquals(64, sessionCaptor.getValue().getTokenHash().length());
    }

    @Test
    void authenticationResolvesTheAccountUsingTheStoredTokenHash() throws Exception {
        String token = "opaque-session-token";
        String tokenHash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        AuthSession session = AuthSession.builder().accountId("account-id").build();
        Account account = Account.builder().id("account-id").email("driver@example.com").build();
        when(authSessionRepository.findByTokenHashAndExpiresAtAfter(any(), any(Instant.class)))
                .thenReturn(Optional.of(session));
        when(accountRepository.findById("account-id")).thenReturn(Optional.of(account));

        assertSame(account, authService.authenticate(token));
    }

    @Test
    void loginRejectsUnknownAccountsInsteadOfCreatingPasswordlessAccounts() {
        when(accountRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());

        assertThrows(AuthService.InvalidCredentialsException.class,
                () -> authService.login("new@example.com", "a-long-password"));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void loginAcceptsTheCorrectPasswordForAnExistingAccount() {
        Account account = Account.builder()
                .id("account-id")
                .email("driver@example.com")
                .passwordHash(new BCryptPasswordEncoder(12).encode("correct-horse-42"))
                .enabled(true)
                .build();
        when(accountRepository.findByEmail("driver@example.com")).thenReturn(Optional.of(account));

        AuthService.LoginResult result = authService.login(" Driver@Example.com ", "correct-horse-42");

        assertSame(account, result.account());
        verify(accountRepository).save(account);
        verify(authSessionRepository).save(any(AuthSession.class));
    }

    @Test
    void loginRejectsPasswordsThatDoNotMatchTheStoredHash() {
        Account account = Account.builder()
                .id("account-id")
                .email("driver@example.com")
                .passwordHash(new BCryptPasswordEncoder(12).encode("correct-horse-42"))
                .enabled(true)
                .build();
        when(accountRepository.findByEmail("driver@example.com")).thenReturn(Optional.of(account));

        assertThrows(AuthService.InvalidCredentialsException.class,
                () -> authService.login("driver@example.com", "wrong-password"));
    }

    @Test
    void registrationRejectsPasswordsThatExceedBcryptsUtf8ByteLimit() {
        String tooManyUtf8Bytes = "é".repeat(37) + "12345678";

        assertThrows(IllegalArgumentException.class,
                () -> authService.register("driver@example.com", tooManyUtf8Bytes));
    }
}
