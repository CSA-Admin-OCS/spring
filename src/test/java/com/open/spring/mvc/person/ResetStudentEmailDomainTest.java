package com.open.spring.mvc.person;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.open.spring.mvc.person.Email.ResetCode;

/**
 * POST /mvc/person/reset/oauth/verify accepts only the school's own email domain, which is the
 * school.student-email-domain setting. FAKE TEST DATA: the account and emails are made up.
 */
class ResetStudentEmailDomainTest {

    private static final String UID = "fake-test-student";

    private int verify(String domain, String googleEmail) throws Exception {
        PersonDetailsService details = mock(PersonDetailsService.class);
        Person person = new Person();
        person.setUid(UID);
        person.setSid("1912345");
        when(details.getByUid(UID)).thenReturn(person);

        PersonViewController controller = new PersonViewController();
        ReflectionTestUtils.setField(controller, "repository", details);
        ReflectionTestUtils.setField(controller, "defaultPassword", "Fake-test-pass1!");
        ReflectionTestUtils.setField(controller, "studentEmailDomain", domain);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        // Person.init reads .env, which a checkout may not have
        try (MockedStatic<Person> people = mockStatic(Person.class);
                MockedStatic<GoogleIdTokenVerifier> google = mockStatic(GoogleIdTokenVerifier.class);
                MockedStatic<ResetCode> codes = mockStatic(ResetCode.class)) {
            people.when(() -> Person.init(anyString())).thenReturn(new Person[0]);
            google.when(() -> GoogleIdTokenVerifier.verifyAndGetEmail(anyString())).thenReturn(googleEmail);
            codes.when(() -> ResetCode.canIssueResetCode(UID)).thenReturn(true);
            codes.when(() -> ResetCode.GenerateResetCode(UID)).thenReturn("fake-test-token");
            return mvc.perform(post("/mvc/person/reset/oauth/verify").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"uid\":\"" + UID + "\",\"idToken\":\"fake\"}")).andReturn().getResponse().getStatus();
        }
    }

    @Test
    void theConfiguredDomainIsAccepted() throws Exception {
        assertEquals(200, verify("stu.powayusd.com", "adal12345@stu.powayusd.com"));
        assertEquals(200, verify("students.example.org", "adal12345@students.example.org"));
    }

    @Test
    void anyOtherDomainIsRefused() throws Exception {
        assertEquals(403, verify("students.example.org", "adal12345@stu.powayusd.com"));
        assertEquals(403, verify("stu.powayusd.com", "adal12345@stu.powayusd.com.example.org"));
        assertEquals(403, verify("stu.powayusd.com", "adal12345@stuxpowayusd.com"));
        assertEquals(403, verify("", "adal12345@stu.powayusd.com"));
    }

    @Test
    void theDigitsMustStillMatchTheStudentId() throws Exception {
        assertEquals(403, verify("stu.powayusd.com", "adal54321@stu.powayusd.com"));
    }
}
