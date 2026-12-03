package com.open.spring.security.rbac;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.server.PathContainer;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * What {@code permissions.json} says about a request, asked while the application runs: the "shadow" phase.
 *
 * <p>The file is read once at startup. For a request and a caller, {@link #decide} answers whether the file would let
 * that caller make it. Nothing here refuses anyone: {@link ShadowAccessFilter} puts the answer beside what the
 * application really did, and {@link #note} writes a difference to the log, so the file can be corrected before
 * anything is enforced.
 *
 * <p>A request is matched to the file's entry by the path pattern Spring matches it by, the most specific pattern
 * winning, as Spring does. A request that no entry matches (a static file, a socket, an unknown address) is not
 * decided: it has no entry to compare with. The check that the file lists every request the controllers answer is
 * {@code PermissionsPolicyTest}, not this class.
 *
 * <p>Switched off with {@code rbac.shadow.enabled=false}. A file that cannot be read is logged and the check stays
 * idle: a failure here must never be the reason the application does not start or a request fails.
 */
@Component
@ConditionalOnProperty(name = "rbac.shadow.enabled", havingValue = "true", matchIfMissing = true)
public class AccessPolicy {

    private static final Logger log = LoggerFactory.getLogger("rbac.shadow");

    /** Where the file is on the classpath. */
    public static final String RESOURCE = "data/permissions.json";

    /** The most distinct differences kept and logged, so a flood of odd requests cannot fill the log or the memory. */
    private static final int MOST_DIFFERENCES = 1000;

    /** What the file says about one request from one caller: allowed or not, for which request, and why. */
    public record Decision(boolean allow, String request, String why, String caller) {
    }

    private record Route(PathPattern pattern, String request, PolicyFile.Entry entry) {
    }

    private final Map<String, List<Route>> routesByMethod;
    private final Map<String, LongAdder> differences = new ConcurrentHashMap<>();

    @Autowired
    public AccessPolicy() {
        this(load());
    }

    /** For tests: a policy already read. */
    public AccessPolicy(PolicyFile.Policy policy) {
        Map<String, List<Route>> routes = new HashMap<>();
        if (policy != null) {
            PathPatternParser parser = new PathPatternParser();
            policy.entries().forEach((request, entry) -> {
                int space = request.indexOf(' ');
                routes.computeIfAbsent(request.substring(0, space), method -> new ArrayList<>())
                        .add(new Route(parser.parse(request.substring(space + 1)), request, entry));
            });
            log.info("permissions (shadow): {} requests read from {}; a difference from what the application does is logged, nobody is refused",
                    policy.entries().size(), RESOURCE);
        }
        this.routesByMethod = routes;
    }

    private static PolicyFile.Policy load() {
        try (InputStream in = AccessPolicy.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                log.error("permissions (shadow): {} is not on the classpath, so no request is compared", RESOURCE);
                return null;
            }
            return PolicyFile.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            log.error("permissions (shadow): {} could not be read, so no request is compared: {}", RESOURCE, e.getMessage());
            return null;
        }
    }

    /** True when the file was read and there is something to compare with. */
    public boolean ready() {
        return !routesByMethod.isEmpty();
    }

    /**
     * Whether the file lets this caller make this request, or null when it has no entry for it.
     *
     * @param method the HTTP method; HEAD is asked as GET, because Spring answers it with the GET handler
     * @param path the path inside the application, with no context path or query
     * @param authentication who is asking, as the security chain has set it; null or anonymous means no login
     */
    public Decision decide(String method, String path, Authentication authentication) {
        String asked = "HEAD".equals(method) ? "GET" : method;
        List<Route> routes = routesByMethod.get(asked);
        if (routes == null) {
            return null;
        }
        PathContainer container = PathContainer.parsePath(path);
        Route best = null;
        for (Route route : routes) {
            if (route.pattern().matches(container) && (best == null || PathPattern.SPECIFICITY_COMPARATOR.compare(route.pattern(), best.pattern()) < 0)) {
                best = route;
            }
        }
        if (best == null) {
            return null;
        }

        boolean signedIn = authentication != null && authentication.isAuthenticated() && !(authentication instanceof AnonymousAuthenticationToken);
        List<String> held = new ArrayList<>();
        if (signedIn) {
            for (GrantedAuthority authority : authentication.getAuthorities()) {
                held.add(authority.getAuthority());
            }
            Collections.sort(held);
        }
        String caller = signedIn ? "signed in with " + (held.isEmpty() ? "no role" : String.join(", ", held)) : "not signed in";

        String level = best.entry().level();
        if (level.equals("anyone")) {
            return new Decision(true, best.request(), "the file lists it as open to anyone", caller);
        }
        if (!signedIn) {
            return new Decision(false, best.request(), "the file wants a login", caller);
        }
        if (level.equals("signed_in")) {
            return new Decision(true, best.request(), "the file wants only a login", caller);
        }
        List<String> wanted = List.of(level.substring("roles:".length()).split(","));
        boolean allowed = held.stream().anyMatch(wanted::contains);
        return new Decision(allowed, best.request(),
                allowed ? "the caller holds a role the file names" : "the file names " + String.join(", ", wanted), caller);
    }

    /**
     * Writes a difference to the log, the first time and then each tenth power of the count (1, 10, 100, ...), so a
     * request that differs a thousand times is a few lines, not a thousand.
     */
    public void note(String chain, String what, Decision decision, String answer) {
        String key = chain + " | " + what + " | " + decision.request() + " | " + decision.caller();
        LongAdder count = differences.get(key);
        if (count == null) {
            if (differences.size() >= MOST_DIFFERENCES) {
                return;
            }
            count = differences.computeIfAbsent(key, k -> new LongAdder());
        }
        count.increment();
        long seen = count.sum();
        for (long step = 1; step <= seen; step *= 10) {
            if (seen == step) {
                log.warn("permissions (shadow): {} {} for {} ({}), and the application {} [{} chain, seen {} time{}]", what, decision.request(),
                        decision.caller(), decision.why(), answer, chain, seen, seen == 1 ? "" : "s");
                break;
            }
        }
    }

    /** What has been noted so far: each difference (chain, what, request, caller) and how many times. For tests and for a look at the state. */
    public Map<String, Long> differences() {
        Map<String, Long> out = new TreeMap<>();
        differences.forEach((key, count) -> out.put(key, count.sum()));
        return out;
    }
}
