package com.open.spring.security;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refuses a form login that is already blocked, before its password is checked. MvcSecurityConfig
 * adds it to the MVC chain and records the failures, in the same LoginFailureLimiter that
 * /authenticate uses. Not a component: Spring Boot would also register it outside the chain.
 */
public class FormLoginFailureFilter extends OncePerRequestFilter {

    private final LoginFailureLimiter loginFailureLimiter;

    public FormLoginFailureFilter(LoginFailureLimiter loginFailureLimiter) {
        this.loginFailureLimiter = loginFailureLimiter;
    }

    /** The username the form login will check. */
    static String username(HttpServletRequest request) {
        String username = request.getParameter("username");
        return username == null ? "" : username;
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        return !("POST".equals(request.getMethod()) && "/login".equals(request.getServletPath()));
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
            @NonNull FilterChain chain) throws ServletException, IOException {
        if (loginFailureLimiter.isBlocked(username(request), request.getRemoteAddr())) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(loginFailureLimiter.windowMinutes() * 60));
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("Too many failed logins for this account. Try again later or reset your password.");
            return;
        }
        chain.doFilter(request, response);
    }
}
