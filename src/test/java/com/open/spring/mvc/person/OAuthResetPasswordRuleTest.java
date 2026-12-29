package com.open.spring.mvc.person;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.Email.ResetCode;
import com.open.spring.security.ActiveSessions;

import jakarta.validation.ConstraintViolationException;

/** A refused new password must not use up the single-use reset token. FAKE TEST DATA. */
class OAuthResetPasswordRuleTest {

    private final PersonDetailsService people = mock(PersonDetailsService.class);
    private final PersonViewController controller = new PersonViewController();
    private Person student;
    private String uid;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "repository", people);
        ReflectionTestUtils.setField(controller, "activeSessions", mock(ActiveSessions.class));
        ReflectionTestUtils.setField(ResetCode.class, "cachedSecret", "fake-test-secret".getBytes(StandardCharsets.UTF_8));
        uid = "fake-test-" + System.nanoTime();
        student = new Person();
        student.setUid(uid);
        when(people.getByUid(uid)).thenReturn(student);
        // What saving does: JPA refuses a password that breaks Person.PASSWORD_RULE
        doAnswer(call -> {
            String password = call.getArgument(0, Person.class).getPassword();
            if (password == null || !password.matches(Person.PASSWORD_PATTERN)) {
                throw new ConstraintViolationException(Set.of());
            }
            return null;
        }).when(people).save(any(Person.class), anyBoolean());
    }

    private HttpStatus complete(String token, String password) {
        PersonViewController.PersonOAuthResetCompleteBody body = new PersonViewController.PersonOAuthResetCompleteBody();
        ReflectionTestUtils.setField(body, "uid", uid);
        ReflectionTestUtils.setField(body, "resetToken", token);
        ReflectionTestUtils.setField(body, "newPassword", password);
        try {
            return HttpStatus.valueOf(controller.resetPasswordOAuthComplete(body).getStatusCode().value());
        } catch (ConstraintViolationException refused) {
            return HttpStatus.BAD_REQUEST; // ExceptionHandlerAdvice
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "short", "nouppercase1!"})
    void aRefusedPasswordLeavesTheTokenUsable(String weak) {
        String token = ResetCode.GenerateResetCode(uid);
        assertEquals(HttpStatus.BAD_REQUEST, complete(token, weak));
        assertEquals(HttpStatus.OK, complete(token, "Goodpass1!"));
        verify(people).save(student, false);
    }

    @Test
    void theTokenStillWorksOnlyOnce() {
        String token = ResetCode.GenerateResetCode(uid);
        assertEquals(HttpStatus.OK, complete(token, "Goodpass1!"));
        assertEquals(HttpStatus.FORBIDDEN, complete(token, "Goodpass2!"));
    }
}
