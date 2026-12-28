package com.karttracker.config;

import com.karttracker.model.Account;
import com.karttracker.service.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class AuthFilter extends OncePerRequestFilter {

    public static final String ACCOUNT_ID_ATTRIBUTE = "authenticatedAccountId";
    public static final String COOKIE_NAME = "karttracker_session";

    private final AuthService authService;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "OPTIONS".equalsIgnoreCase(request.getMethod())
                || path.equals("/api/auth/register")
                || path.equals("/api/auth/login")
                || path.equals("/api/races/blueprints")
                || path.startsWith("/api/lanes/shared/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = readToken(request);
        Account account = authService.authenticate(token);
        if (account == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Sign in to continue\"}");
            return;
        }
        request.setAttribute(ACCOUNT_ID_ATTRIBUTE, account.getId());
        request.setAttribute("authenticatedEmail", account.getEmail());
        request.setAttribute("authToken", token);
        chain.doFilter(request, response);
    }

    public static String readToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) return cookie.getValue();
        }
        return null;
    }
}
