package com.open.spring.mvc.bathroom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/** POST /api/bathroom/removeFront must free the "away" slot of the student it removes. */
class BathroomRemoveFrontTest {

    @Test
    void removingTheStudentWhoIsOutLeavesNobodyAway() {
        BathroomQueue queue = new BathroomQueue("teacher@example.com", "ada,grace");
        queue.approveStudent(); // ada is out
        BathroomQueueJPARepository repository = mock(BathroomQueueJPARepository.class);
        when(repository.findByTeacherEmail("teacher@example.com")).thenReturn(Optional.of(queue));
        BathroomQueueApiController controller = new BathroomQueueApiController();
        ReflectionTestUtils.setField(controller, "repository", repository);
        BathroomQueueApiController.QueueDto body = new BathroomQueueApiController.QueueDto();
        ReflectionTestUtils.setField(body, "teacherEmail", "teacher@example.com");

        assertEquals(HttpStatus.OK, controller.removeFrontStudent(body).getStatusCode());

        assertEquals("grace", queue.getPeopleQueue());
        assertEquals(0, queue.getAway(), "grace was never approved, so nobody is away");
    }
}
