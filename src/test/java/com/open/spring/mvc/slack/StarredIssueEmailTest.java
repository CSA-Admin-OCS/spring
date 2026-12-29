package com.open.spring.mvc.slack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.comment.Comment;
import com.open.spring.mvc.comment.CommentJPA;
import com.open.spring.mvc.person.Email.Email;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** What someone who starred an issue reads when it gets a comment. FAKE TEST DATA; no mail is sent. */
class StarredIssueEmailTest {

    @Test
    void theEmailHasLineBreaksNotBackslashes() {
        PersonJpaRepository people = mock(PersonJpaRepository.class);
        CommentJPA comments = mock(CommentJPA.class);
        EmailNotificationService service = new EmailNotificationService();
        ReflectionTestUtils.setField(service, "personRepository", people);
        ReflectionTestUtils.setField(service, "commentJPA", comments);
        Person fan = new Person();
        fan.setEmail("fan@example.com");
        when(people.findByUid("fan")).thenReturn(fan);
        when(comments.findByAssignmentAndText("issue-3::star", "star"))
                .thenReturn(List.of(new Comment("issue-3::star", "star", "fan")));
        CalendarIssue issue = new CalendarIssue();
        ReflectionTestUtils.setField(issue, "id", 3L);
        issue.setTitle("Fix login");

        try (MockedStatic<Email> email = mockStatic(Email.class)) {
            service.notifyAllStarredIssueFollowers(issue, new Comment("issue-3", "Done", "alice"));

            ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
            email.verify(() -> Email.sendEmail(eq("fan@example.com"), anyString(), body.capture()));
            assertEquals("alice replied to an issue you starred:\n\nFix login\nIssue ID: 3\n\nDone", body.getValue());
        }
    }
}
