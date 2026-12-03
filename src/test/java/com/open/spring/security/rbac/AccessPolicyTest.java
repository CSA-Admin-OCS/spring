package com.open.spring.security.rbac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.open.spring.security.rbac.AccessPolicy.Decision;
import com.open.spring.security.rbac.ControllerInventory.Handler;

/** The shadow check's answer to "would permissions.json let this caller make this request". */
class AccessPolicyTest {

    private static final String FILE = """
            {"role_names": ["ROLE_ADMIN", "ROLE_TEACHER"], "public": ["POST /authenticate"], "public_restricted": [],
             "legacy_open": [{"owner": "misc", "requests": ["GET /open"]}],
             "signed_in": ["GET /me", "GET /things/{id}", "GET /things/new"],
             "roles": [{"roles": ["ROLE_ADMIN"], "requests": ["DELETE /x/{id}", "GET /things/new/{kind}"]},
                       {"roles": ["ROLE_TEACHER", "ROLE_ADMIN"], "requests": ["GET /staff"]}]}
            """;

    private static final AccessPolicy POLICY = new AccessPolicy(PolicyFile.parse(FILE));

    private static Authentication nobody() {
        return new AnonymousAuthenticationToken("key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
    }

    private static Authentication holding(String... roles) {
        List<SimpleGrantedAuthority> held = new ArrayList<>();
        for (String role : roles) {
            held.add(new SimpleGrantedAuthority(role));
        }
        return UsernamePasswordAuthenticationToken.authenticated("someone", null, held);
    }

    @Test
    void aRequestOpenToAnyoneIsAllowedWithOrWithoutALogin() {
        assertTrue(POLICY.decide("GET", "/open", nobody()).allow());
        assertTrue(POLICY.decide("GET", "/open", null).allow());
        assertTrue(POLICY.decide("POST", "/authenticate", holding()).allow());
    }

    @Test
    void aRequestThatNeedsALoginRefusesNoLoginAndAcceptsAnyoneSignedIn() {
        assertFalse(POLICY.decide("GET", "/me", nobody()).allow());
        assertFalse(POLICY.decide("GET", "/me", null).allow());
        assertTrue(POLICY.decide("GET", "/me", holding()).allow(), "signed in with no role is still signed in");
        assertTrue(POLICY.decide("GET", "/me", holding("ROLE_TEACHER")).allow());
    }

    @Test
    void aRequestForRolesAllowsOnlyThoseRoles() {
        assertTrue(POLICY.decide("GET", "/staff", holding("ROLE_TEACHER")).allow());
        assertTrue(POLICY.decide("GET", "/staff", holding("ROLE_ADMIN", "ROLE_USER")).allow());
        assertFalse(POLICY.decide("GET", "/staff", holding("ROLE_USER")).allow());
        assertFalse(POLICY.decide("GET", "/staff", holding()).allow());
        assertFalse(POLICY.decide("GET", "/staff", nobody()).allow());
        assertFalse(POLICY.decide("DELETE", "/x/7", holding("ROLE_TEACHER")).allow());
        assertTrue(POLICY.decide("DELETE", "/x/7", holding("ROLE_ADMIN")).allow());
    }

    @Test
    void anAuthenticationThatIsNotAuthenticatedIsNotALogin() {
        Authentication notYet = new UsernamePasswordAuthenticationToken("someone", "secret");
        assertFalse(POLICY.decide("GET", "/me", notYet).allow());
    }

    @Test
    void theMostSpecificPatternWins() {
        assertEquals("GET /things/new", POLICY.decide("GET", "/things/new", holding()).request());
        assertEquals("GET /things/{id}", POLICY.decide("GET", "/things/5", holding()).request());
        assertEquals("GET /things/new/{kind}", POLICY.decide("GET", "/things/new/a", holding("ROLE_ADMIN")).request());
    }

    @Test
    void aRequestTheFileSaysNothingAboutHasNoDecision() {
        assertNull(POLICY.decide("GET", "/not/listed", nobody()));
        assertNull(POLICY.decide("PUT", "/me", holding()), "another method is another request");
        assertNull(POLICY.decide("GET", "/me/extra", holding()), "a variable does not match across a slash");
        assertNull(POLICY.decide("GET", "/x/7", holding("ROLE_ADMIN")), "DELETE /x/{id} is not GET");
    }

    @Test
    void headIsAskedAsGet() {
        assertTrue(POLICY.decide("HEAD", "/open", null).allow());
        assertFalse(POLICY.decide("HEAD", "/me", nobody()).allow());
    }

    @Test
    void theDecisionNamesTheRequestAndTheCallerWithoutAnyIdentity() {
        Decision decision = POLICY.decide("GET", "/staff", holding("ROLE_USER"));
        assertEquals("GET /staff", decision.request());
        assertEquals("signed in with ROLE_USER", decision.caller());
        assertFalse(decision.toString().contains("someone"), "the log must not carry who the caller is");
        assertEquals("not signed in", POLICY.decide("GET", "/me", null).caller());
        assertEquals("signed in with no role", POLICY.decide("GET", "/me", holding()).caller());
    }

    @Test
    void aPolicyThatWasNotReadIsIdleAndDecidesNothing() {
        AccessPolicy idle = new AccessPolicy((PolicyFile.Policy) null);
        assertFalse(idle.ready());
        assertNull(idle.decide("GET", "/open", null));
    }

    @Test
    void theApplicationsOwnFileLoadsFromTheClasspath() throws Exception {
        AccessPolicy loaded = new AccessPolicy();
        assertTrue(loaded.ready(), "src/main/resources/data/permissions.json should be on the classpath");
        PolicyFile.Policy file = PolicyFile.parse(java.nio.file.Files.readString(java.nio.file.Path.of(PolicyFile.PATH)));
        assertNotNull(file);
        // a request the file lists as open to anyone is allowed to a caller with no login
        String open = file.entries().entrySet().stream().filter(e -> e.getValue().level().equals("anyone")).map(Map.Entry::getKey).findFirst().orElseThrow();
        String path = ProbeContext.concrete(open.substring(open.indexOf(' ') + 1));
        assertTrue(loaded.decide(open.substring(0, open.indexOf(' ')), path, null).allow(), open);
    }

    @Test
    void everyRequestOfTheApplicationIsMatchedToItsOwnEntry() throws Exception {
        AccessPolicy loaded = new AccessPolicy();
        PolicyFile.Policy file = PolicyFile.parse(java.nio.file.Files.readString(java.nio.file.Path.of(PolicyFile.PATH)));
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, List<Handler>> request : Probe.requests(ControllerInventory.scan()).entrySet()) {
            String method = request.getKey().substring(0, request.getKey().indexOf(' '));
            String pattern = request.getKey().substring(method.length() + 1);
            Decision decision = loaded.decide(method, ProbeContext.concrete(pattern), null);
            if (decision == null) {
                wrong.add(request.getKey() + " matched no entry");
            } else if (!file.levelOf(decision.request()).equals(file.levelOf(request.getKey()))) {
                // two controllers may map the same path under different variable names ("/{id}" and "/{userId}"):
                // Spring sees two mappings, a path pattern sees one path, so what must agree is the level
                wrong.add(request.getKey() + " was matched to " + decision.request() + ", which the file gives a different level");
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + " requests matched to the wrong entry: " + wrong.stream().limit(8).toList());
    }

    @Test
    void aDifferenceIsLoggedTheFirstTimeAndThenOnlyAtEachPowerOfTen() {
        AccessPolicy policy = new AccessPolicy(PolicyFile.parse(FILE));
        Decision decision = policy.decide("GET", "/me", null);
        for (int i = 0; i < 25; i++) {
            policy.note("api", "would refuse", decision, "answered 200");
        }
        assertEquals(Map.of("api | would refuse | GET /me | not signed in", 25L), policy.differences(), "every one is counted");
    }

    @Test
    void theNumberOfDistinctDifferencesKeptIsBounded() {
        AccessPolicy policy = new AccessPolicy(PolicyFile.parse(FILE));
        for (int i = 0; i < 1500; i++) {
            policy.note("api", "would refuse", new Decision(false, "GET /r" + i, "why", "not signed in"), "answered 200");
        }
        assertEquals(1000, policy.differences().size());
    }

    @Test
    void theShadowCheckIsOnUnlessSwitchedOff() {
        org.springframework.boot.test.context.runner.ApplicationContextRunner runner =
                new org.springframework.boot.test.context.runner.ApplicationContextRunner().withUserConfiguration(AccessPolicy.class);
        runner.run(context -> assertEquals(1, context.getBeansOfType(AccessPolicy.class).size(), "on by default"));
        runner.withPropertyValues("rbac.shadow.enabled=true")
                .run(context -> assertEquals(1, context.getBeansOfType(AccessPolicy.class).size()));
        runner.withPropertyValues("rbac.shadow.enabled=false")
                .run(context -> assertEquals(0, context.getBeansOfType(AccessPolicy.class).size(), "off when switched off"));
    }
}
