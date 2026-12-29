package com.open.spring.mvc.assignments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Initializing a presentation queue starts it afresh, also when the assignment already has one. */
class AssignmentQueueInitTest {

    @Test
    void initializingAgainReplacesTheQueue() {
        Assignment assignment = new Assignment("Demo", "homework", "", 1.0, "10/25/2026");
        ReflectionTestUtils.setField(assignment, "assignmentQueue", new AssignmentQueue());
        assignment.initQueue(List.of("Ada", "Bob", "Cy"), 5L);
        assignment.addQueue("Ada");
        assignment.doneQueue("Ada");
        assignment.addQueue("Bob");

        assignment.initQueue(List.of("Ada", "Bob", "Cy"), 10L);

        AssignmentQueue queue = assignment.getAssignmentQueue();
        assertEquals(List.of("Ada", "Bob", "Cy"), queue.getWorking());
        assertEquals(List.of(), queue.getWaiting());
        assertEquals(List.of(), queue.getCompleted());
        assertEquals(10L, assignment.getPresentationLength());
    }
}
