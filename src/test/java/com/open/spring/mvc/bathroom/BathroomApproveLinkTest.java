package com.open.spring.mvc.bathroom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/** GET /api/bathroom/approveLink must really mark the student as away. */
class BathroomApproveLinkTest {

    private static final String TEACHER = "teacher@example.com";

    private final BathroomQueue queue = new BathroomQueue(TEACHER, "ada,grace");
    private final BathroomQueueApiController controller = new BathroomQueueApiController();

    @BeforeEach
    void setUp() {
        BathroomQueueJPARepository repository = mock(BathroomQueueJPARepository.class);
        when(repository.findByTeacherEmail(TEACHER)).thenReturn(Optional.of(queue));
        ReflectionTestUtils.setField(controller, "repository", repository);
    }

    @Test
    void theLinkMarksTheFrontStudentAwayOnce() {
        assertEquals(HttpStatus.OK, controller.approveStudentViaLink(TEACHER, "ada").getStatusCode());
        assertEquals(1, queue.getAway());

        assertEquals(HttpStatus.OK, controller.approveStudentViaLink(TEACHER, "ada").getStatusCode());
        assertEquals(1, queue.getAway(), "opening the link twice must not approve the next student");
    }

    @Test
    void theNextStudentWaitsUntilThereIsRoom() {
        controller.approveStudentViaLink(TEACHER, "ada");
        assertEquals(HttpStatus.BAD_REQUEST, controller.approveStudentViaLink(TEACHER, "grace").getStatusCode());

        queue.setMaxOccupancy(2);
        assertEquals(HttpStatus.OK, controller.approveStudentViaLink(TEACHER, "grace").getStatusCode());
        assertEquals(2, queue.getAway());
    }

    @Test
    void aStudentFurtherBackIsRefused() {
        assertEquals(HttpStatus.BAD_REQUEST, controller.approveStudentViaLink(TEACHER, "grace").getStatusCode());
        assertEquals(0, queue.getAway());
    }
}
