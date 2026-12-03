package com.open.spring.security.rbac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import com.open.spring.security.rbac.ProbeContext.Caller;

/**
 * The shadow filter on the two small fixture chains, whose rules have known answers: it changes no answer, and it notes
 * exactly the requests where the file and the chain differ.
 */
class ShadowAccessFilterTest {

    /**
     * Written to agree with the fixture chains except in three places, on purpose: the file asks for a login where the
     * API chain asks for nothing (GET /api/open/x), lets anyone where the API chain wants an admin (GET /api/admin/x),
     * and asks only for a login where the page chain wants a teacher (GET /page/staff).
     */
    private static final String FILE = """
            {"role_names": ["ROLE_ADMIN", "ROLE_TEACHER", "ROLE_USER", "ROLE_STUDENT"], "public": ["GET /api/admin/x", "GET /page/open"],
             "public_restricted": [], "legacy_open": [],
             "signed_in": ["GET /api/open/x", "GET /api/signed/x", "GET /page/staff", "GET /page/other"],
             "roles": [{"roles": ["ROLE_ADMIN", "ROLE_TEACHER"], "requests": ["GET /api/staff/x"]}]}
            """;

    private static final String[][] REQUESTS = {
        {"GET", "/api/open/x"}, {"GET", "/api/signed/x"}, {"GET", "/api/staff/x"}, {"GET", "/api/admin/x"},
        {"GET", "/api/other/x"}, {"GET", "/page/open"}, {"GET", "/page/staff"}, {"GET", "/page/other"}, {"POST", "/api/open/x"},
    };

    private static Map<String, String> askAll(ProbeContext context) {
        Map<String, String> answers = new LinkedHashMap<>();
        for (String[] request : REQUESTS) {
            for (Caller caller : Caller.values()) {
                answers.put(request[0] + " " + request[1] + " as " + caller, context.ask(request[0], request[1], caller));
            }
        }
        return answers;
    }

    @Test
    void itChangesNoAnswerForAnyCallerOnAnyRequest() {
        Map<String, String> without;
        try (ProbeContext plain = ProbeContext.fixture()) {
            without = askAll(plain);
        }
        try (ProbeContext shadowed = ProbeContext.fixtureWithShadow(new AccessPolicy(PolicyFile.parse(FILE)))) {
            assertEquals(without, askAll(shadowed));
        }
    }

    @Test
    void itNotesExactlyTheRequestsWhereTheFileAndTheChainDiffer() {
        AccessPolicy policy = new AccessPolicy(PolicyFile.parse(FILE));
        try (ProbeContext shadowed = ProbeContext.fixtureWithShadow(policy)) {
            askAll(shadowed);
        }
        Map<String, Long> differences = new TreeMap<>(policy.differences());

        // the file asks for a login, the chain asks for nothing: each caller with no login reached it
        assertEquals(3L, differences.get("api | would refuse | GET /api/open/x | not signed in"), "no login, a bad token, an expired token");
        // the file wants a login for GET /page/other and so does the chain, so nothing is noted for it
        // the file lets anyone, the chain wants an admin: every caller but the admin was refused
        assertEquals(3L, differences.get("api | would allow | GET /api/admin/x | not signed in"));
        for (String role : new String[] {"ROLE_USER", "ROLE_STUDENT", "ROLE_MENTOR", "ROLE_TEACHER", "ROLE_ASSIGNMENT_SYNC"}) {
            assertEquals(1L, differences.get("api | would allow | GET /api/admin/x | signed in with " + role), role);
        }
        assertEquals(1L, differences.get("api | would allow | GET /api/admin/x | signed in with no role"));
        assertTrue(!differences.containsKey("api | would allow | GET /api/admin/x | signed in with ROLE_ADMIN"));
        // the file asks only for a login, the page chain wants a teacher: everyone signed in but a teacher was refused
        assertEquals(1L, differences.get("mvc | would allow | GET /page/staff | signed in with ROLE_STUDENT"));
        assertTrue(!differences.containsKey("mvc | would allow | GET /page/staff | signed in with ROLE_TEACHER"));

        // and nothing else: every other request agrees for every caller
        differences.keySet().forEach(key -> assertTrue(
                key.contains("GET /api/open/x") || key.contains("GET /api/admin/x") || key.contains("GET /page/staff"), "unexpected difference: " + key));
    }

    @Test
    void aRequestTheFileHasNoEntryForIsNotCompared() {
        AccessPolicy policy = new AccessPolicy(PolicyFile.parse(FILE));
        try (ProbeContext shadowed = ProbeContext.fixtureWithShadow(policy)) {
            for (Caller caller : Caller.values()) {
                shadowed.ask("GET", "/api/other/x", caller);
            }
        }
        assertTrue(policy.differences().isEmpty(), policy.differences().toString());
    }

    @Test
    void aFaultInTheCheckNeverChangesAnAnswer() {
        AccessPolicy broken = new AccessPolicy(PolicyFile.parse(FILE)) {
            @Override
            public Decision decide(String method, String path, Authentication authentication) {
                throw new IllegalStateException("the check is broken");
            }

            @Override
            public void note(String chain, String what, Decision decision, String answer) {
                throw new IllegalStateException("the log is broken");
            }
        };
        Map<String, String> without;
        try (ProbeContext plain = ProbeContext.fixture()) {
            without = askAll(plain);
        }
        try (ProbeContext shadowed = ProbeContext.fixtureWithShadow(broken)) {
            assertEquals(without, askAll(shadowed));
        }
    }

    @Test
    void aFaultWhileNotingADifferenceNeverChangesAnAnswer() {
        AccessPolicy noisy = new AccessPolicy(PolicyFile.parse(FILE)) {
            @Override
            public void note(String chain, String what, Decision decision, String answer) {
                throw new IllegalStateException("the log is broken");
            }
        };
        Map<String, String> without;
        try (ProbeContext plain = ProbeContext.fixture()) {
            without = askAll(plain);
        }
        try (ProbeContext shadowed = ProbeContext.fixtureWithShadow(noisy)) {
            assertEquals(without, askAll(shadowed));
        }
    }
}
