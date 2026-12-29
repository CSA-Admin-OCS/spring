package com.open.spring.mvc.bathroom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** An approval that is refused must leave the student's request in place. */
class ApprovalKeepsRequestTest {

    private static final String TEACHER = "teacher@example.com";
    private static final String STUDENT = "Ada Lovelace";

    private final PersonJpaRepository people = mock(PersonJpaRepository.class);
    private final ApprovalRequest pending = new ApprovalRequest(TEACHER, STUDENT, null);
    private final ApprovalRequestApiController controller = new ApprovalRequestApiController();
    private ApprovalRequestJPARepository requests;

    @BeforeEach
    void setUp() {
        // Answers any lookup that returns an Optional with the pending request
        requests = mock(ApprovalRequestJPARepository.class, invocation ->
                invocation.getMethod().getReturnType() == Optional.class ? Optional.of(pending) : null);
        BathroomQueueJPARepository queues = mock(BathroomQueueJPARepository.class);
        when(queues.findByTeacherEmail(TEACHER)).thenReturn(Optional.empty());
        ReflectionTestUtils.setField(controller, "approvalRepository", requests);
        ReflectionTestUtils.setField(controller, "personRepository", people);
        ReflectionTestUtils.setField(controller, "bathroomQueueRepository", queues);
    }

    private HttpStatus approve(String timeIn) {
        return (HttpStatus) controller.approveRequest(new ApprovalRequest(TEACHER, STUDENT, timeIn)).getStatusCode();
    }

    @Test
    void aMissingOrUnreadableTimeKeepsTheRequest() {
        when(people.findByName(STUDENT)).thenReturn(new Person());

        assertEquals(HttpStatus.BAD_REQUEST, approve(null));
        assertEquals(HttpStatus.BAD_REQUEST, approve("24:05:00")); // some browsers write midnight as 24
        verify(requests, never()).delete(any());
    }

    @Test
    void anUnknownStudentKeepsTheRequest() {
        assertEquals(HttpStatus.NOT_FOUND, approve("08:05:00"));
        verify(requests, never()).delete(any());
    }

    @Test
    void anApprovalRemovesTheRequest() {
        Person student = new Person();
        student.setName(STUDENT);
        when(people.findByName(STUDENT)).thenReturn(student);

        assertEquals(HttpStatus.OK, approve("08:05:00"));
        verify(requests).delete(pending);
    }
}
