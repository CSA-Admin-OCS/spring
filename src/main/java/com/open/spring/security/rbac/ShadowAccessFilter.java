package com.open.spring.security.rbac;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The shadow check: for each request, what {@code permissions.json} says next to what the application did.
 *
 * <p>It sits in a security chain just before the chain's own authorization, so the caller is already signed in by
 * the chain's filters. It works out the file's answer first, lets the request go on exactly as it would have, and
 * then looks at how the request ended:
 * <ul>
 *   <li>the file would refuse the caller and the application answered it: logged as "would refuse";</li>
 *   <li>the file would allow the caller and the security layer refused (the chain's rules or a guard annotation
 *       threw): logged as "would allow".</li>
 * </ul>
 * A 401 or 403 that a handler wrote itself is not counted as the second kind, because the file does not describe checks
 * written inside handlers.
 *
 * <p>It never changes an answer. Everything it does itself is inside a catch, so a fault here is logged and the
 * request goes on; what the rest of the chain throws is passed on untouched.
 */
public final class ShadowAccessFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger("rbac.shadow");

    private final AccessPolicy policy;
    private final String chain;

    /** @param chain which chain this filter sits in ("api" or "mvc"), written to the log so a difference can be found */
    public ShadowAccessFilter(AccessPolicy policy, String chain) {
        this.policy = policy;
        this.chain = chain;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "OPTIONS".equals(request.getMethod()) || !policy.ready();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filters)
            throws ServletException, IOException {
        AccessPolicy.Decision decision = decide(request);
        try {
            filters.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            if (decision != null && decision.allow() && refusedBySecurity(e)) {
                note("would allow", decision, "refused it");
            }
            throw e;
        }
        if (decision != null && !decision.allow() && !refused(response)) {
            note("would refuse", decision, "answered " + response.getStatus());
        }
    }

    private AccessPolicy.Decision decide(HttpServletRequest request) {
        try {
            String path = request.getRequestURI();
            String context = request.getContextPath();
            if (context != null && !context.isEmpty() && path.startsWith(context)) {
                path = path.substring(context.length());
            }
            return policy.decide(request.getMethod(), path, SecurityContextHolder.getContext().getAuthentication());
        } catch (RuntimeException e) {
            log.error("permissions (shadow): the check failed for a {} request: {}", request.getMethod(), e.toString());
            return null;
        }
    }

    private void note(String what, AccessPolicy.Decision decision, String answer) {
        try {
            policy.note(chain, what, decision, answer);
        } catch (RuntimeException e) {
            log.error("permissions (shadow): a difference could not be logged: {}", e.toString());
        }
    }

    /** A refusal: 401, 403, or a redirect to the login page, which is what the page chain gives a caller with no login. */
    private static boolean refused(HttpServletResponse response) {
        int status = response.getStatus();
        if (status == 401 || status == 403) {
            return true;
        }
        String location = response.getHeader("Location");
        return status >= 300 && status < 400 && location != null && location.contains("/login");
    }

    /** True when the security layer refused: its exception, however many wrappers the servlet container put around it. */
    private static boolean refusedBySecurity(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause() == e ? null : e.getCause()) {
            if (e instanceof AccessDeniedException || e instanceof AuthenticationException) {
                return true;
            }
        }
        return false;
    }
}
