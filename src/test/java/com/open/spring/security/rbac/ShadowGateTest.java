package com.open.spring.security.rbac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.open.spring.security.rbac.AccessPolicy.Decision;
import com.open.spring.security.rbac.ControllerInventory.Handler;
import com.open.spring.security.rbac.ProbeContext.Caller;

/**
 * The gate for the shadow phase: on this application's real chains, with its real permissions.json.
 *
 * <p>Two things must hold before anything is enforced from the file. The file must never be looser than the chains:
 * where a chain refused a caller, the file refuses that caller too. And putting the shadow check into the chains must
 * change no answer to any caller on any request.
 *
 * <p>Where the file is stricter than the chains, the request has a guard annotation the probe's stand-in controller
 * does not run: the file is the chain's answer narrowed by the guard, so for those requests "would refuse, and the
 * stand-in answered" is expected, and only those.
 */
class ShadowGateTest {

    private static ProbeContext plain;
    private static List<Probe.Probed> probed;
    private static AccessPolicy policy;
    private static List<Probe.Probed> shadowedAnswers;

    @BeforeAll
    static void askEverything() throws Exception {
        List<Handler> inventory = ControllerInventory.scan();
        plain = ProbeContext.real();
        probed = Probe.run(plain, inventory);
        policy = new AccessPolicy();
        try (ProbeContext shadowed = ProbeContext.realWithShadow(policy)) {
            shadowedAnswers = Probe.run(shadowed, inventory);
        }
    }

    @AfterAll
    static void close() {
        plain.close();
    }

    private static Authentication as(Caller caller) {
        return switch (caller) {
            case ANONYMOUS, INVALID_TOKEN, EXPIRED_TOKEN ->
                new AnonymousAuthenticationToken("key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
            default -> UsernamePasswordAuthenticationToken.authenticated("someone", null,
                    caller.role == null ? List.of() : List.of(new SimpleGrantedAuthority(caller.role)));
        };
    }

    private static boolean guarded(Probe.Probed p) {
        return p.handlers().stream().anyMatch(h -> !h.guards().isEmpty());
    }

    @Test
    void thePolicyWasReadFromTheClasspath() {
        assertTrue(policy.ready());
        assertTrue(probed.size() > 600, "asked " + probed.size() + " requests");
    }

    @Test
    void theFileIsNeverLooserThanTheChains() {
        List<String> looser = new ArrayList<>();
        for (Probe.Probed p : probed) {
            for (Map.Entry<Caller, String> answer : p.answers().entrySet()) {
                Decision decision = policy.decide(p.method(), ProbeContext.concrete(p.pattern()), as(answer.getKey()));
                assertNotNull(decision, p.request() + " has no entry in the file");
                if (!answer.getValue().equals("reached") && decision.allow()) {
                    looser.add(p.request() + " as " + answer.getKey() + ": the chain gave " + answer.getValue() + ", the file allows");
                }
            }
        }
        assertTrue(looser.isEmpty(), looser.size() + " answers where the file is looser: " + looser.stream().limit(8).toList());
    }

    @Test
    void whereARequestHasNoGuardTheFileAndTheChainsAgreeForEveryCaller() {
        List<String> differ = new ArrayList<>();
        for (Probe.Probed p : probed) {
            if (guarded(p)) {
                continue;
            }
            for (Map.Entry<Caller, String> answer : p.answers().entrySet()) {
                Decision decision = policy.decide(p.method(), ProbeContext.concrete(p.pattern()), as(answer.getKey()));
                if (decision.allow() != answer.getValue().equals("reached")) {
                    differ.add(p.request() + " as " + answer.getKey() + ": the chain gave " + answer.getValue() + ", the file " + (decision.allow() ? "allows" : "refuses"));
                }
            }
        }
        assertTrue(differ.isEmpty(), differ.size() + " differences: " + differ.stream().limit(8).toList());
    }

    @Test
    void theShadowCheckInTheChainsChangesNoAnswerForAnyCallerOnAnyRequest() {
        assertEquals(probed.size(), shadowedAnswers.size());
        for (int i = 0; i < probed.size(); i++) {
            assertEquals(probed.get(i).request(), shadowedAnswers.get(i).request());
            assertEquals(probed.get(i).answers(), shadowedAnswers.get(i).answers(), probed.get(i).request());
        }
    }

    @Test
    void theShadowCheckNotesNoRequestThatTheFileAllowsAndTheChainRefused() {
        List<String> would = policy.differences().keySet().stream().filter(key -> key.contains("| would allow |")).toList();
        assertTrue(would.isEmpty(), "the file is looser than a chain for " + would);
    }

    @Test
    void theShadowCheckNotesOnlyRequestsThatHaveAGuardAnnotation() {
        List<String> guarded = probed.stream().filter(ShadowGateTest::guarded).map(Probe.Probed::request).toList();
        List<String> unexpected = policy.differences().keySet().stream().filter(key -> {
            String request = key.split(" \\| ")[2];
            return !guarded.contains(request);
        }).toList();
        assertTrue(unexpected.isEmpty(), "a difference on a request with no guard: " + unexpected.stream().limit(8).toList());
    }
}
