package com.open.spring.mvc.person;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.security.ActiveSessions;

/** Setting a password with Flask's statement after a staff-issued code. FAKE TEST DATA throughout. */
class StaffResetTest {

    private static final String SECRET = "fake-test-secret-" + UUID.randomUUID();
    private static final String UID = "fake-test-person";

    private final PersonDetailsService details = mock(PersonDetailsService.class);
    private final ActiveSessions sessions = mock(ActiveSessions.class);
    private PersonViewController controller;
    private Person person;

    @BeforeEach
    void setUp() {
        controller = new PersonViewController();
        ReflectionTestUtils.setField(controller, "repository", details);
        ReflectionTestUtils.setField(controller, "activeSessions", sessions);
        ReflectionTestUtils.setField(controller, "staffResetSecret", SECRET);
        person = new Person();
        person.setUid(UID);
        person.setRoles(new ArrayList<>(List.of("ROLE_MENTOR")));
        when(details.getByUid(UID)).thenReturn(person);
    }

    private static String sign(String json, String label, String secret) throws Exception {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String body = encoder.encodeToString(json.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return body + "." + encoder.encodeToString(mac.doFinal((label + body).getBytes(StandardCharsets.UTF_8)));
    }

    private static String json(String uid, boolean byAdmin, long inSeconds) {
        return "{\"by_admin\":" + byAdmin + ",\"exp\":" + (Instant.now().getEpochSecond() + inSeconds)
                + ",\"id\":\"" + UUID.randomUUID() + "\",\"uid\":\"" + uid + "\"}";
    }

    private static String statement(boolean byAdmin) throws Exception {
        return sign(json(UID, byAdmin, 300), "staff-reset-v1:", SECRET);
    }

    private int reset(String statement) {
        PersonViewController.PersonStaffResetBody body = new PersonViewController.PersonStaffResetBody();
        ReflectionTestUtils.setField(body, "statement", statement);
        ReflectionTestUtils.setField(body, "newPassword", "Fake-test-password-1!");
        return controller.resetPasswordStaffStatement(body).getStatusCode().value();
    }

    @Test
    void aGoodStatementSetsThePasswordOnceAndEndsSessions() throws Exception {
        String once = statement(false);
        assertEquals(200, reset(once));
        assertEquals(403, reset(once));
        verify(details, times(1)).save(person, false);
        verify(sessions).expire(UID);
    }

    @Test
    void aForgedExpiredOrOtherPurposeStatementChangesNothing() throws Exception {
        for (String bad : new String[] {
                sign(json(UID, true, 300), "staff-reset-v1:", "fake-test-other-secret"),
                sign(json(UID, true, 300), "mentor-role-v1:", SECRET),
                sign(json(UID, true, -5), "staff-reset-v1:", SECRET),
                "nonsense", "a.b", ""}) {
            assertEquals(403, reset(bad), bad);
        }
        verify(details, never()).save(any(Person.class), anyBoolean());
    }

    @Test
    void aTeachersStatementCanNotResetAnAdminOrTeacherAccount() throws Exception {
        for (String role : List.of("ROLE_ADMIN", "ROLE_TEACHER")) {
            person.setRoles(new ArrayList<>(List.of(role)));
            assertEquals(403, reset(statement(false)), role);
        }
        verify(details, never()).save(any(Person.class), anyBoolean());
        assertEquals(200, reset(statement(true)));
    }

    @Test
    void anUnknownAccountIsNotFound() throws Exception {
        assertEquals(404, reset(sign(json("fake-test-nobody", true, 300), "staff-reset-v1:", SECRET)));
    }

    @Test
    void aRefusedPasswordDoesNotUseTheStatementUp() throws Exception {
        String once = statement(false);
        doThrow(new IllegalArgumentException("weak")).when(details).save(person, false);
        assertThrows(IllegalArgumentException.class, () -> reset(once));
        org.mockito.Mockito.reset(details);
        when(details.getByUid(UID)).thenReturn(person);
        assertEquals(200, reset(once));
    }

    @Test
    void withNoSharedSecretNothingIsAccepted() throws Exception {
        ReflectionTestUtils.setField(controller, "staffResetSecret", "");
        assertEquals(403, reset(statement(true)));
    }
}
