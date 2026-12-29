package com.open.spring.mvc.assignments;

import static com.open.spring.mvc.assignments.AssignmentCreatorFixtures.assignment;
import static com.open.spring.mvc.assignments.AssignmentCreatorFixtures.student;
import static com.open.spring.mvc.assignments.AssignmentCreatorFixtures.submission;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.assignments.AssignmentsApiController.AssignmentDto;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** GET /api/assignments/assigned lists each assignment the caller grades once. */
class AssignedAssignmentsTest {

    @Test
    void anAssignmentIsListedOnceHoweverManyOfItsSubmissionsTheCallerGrades() {
        Person gus = student(1L, "gus");
        Assignment whole = assignment(10L, "whole");
        Assignment peer = assignment(11L, "peer");
        PersonJpaRepository people = mock(PersonJpaRepository.class);
        when(people.findByUid("gus")).thenReturn(gus);
        AssignmentJpaRepository assignments = mock(AssignmentJpaRepository.class);
        when(assignments.findByAssignedGraders(gus)).thenReturn(List.of(whole));
        AssignmentSubmissionJPA submissions = mock(AssignmentSubmissionJPA.class);
        List<AssignmentSubmission> graded = List.of(submission(100L, whole), submission(101L, peer),
                submission(102L, peer), submission(103L, peer));
        when(submissions.findByAssignedGraders(gus)).thenReturn(graded);
        AssignmentsApiController controller = new AssignmentsApiController();
        ReflectionTestUtils.setField(controller, "personRepo", people);
        ReflectionTestUtils.setField(controller, "assignmentRepo", assignments);
        ReflectionTestUtils.setField(controller, "submissionRepo", submissions);

        List<?> listed = (List<?>) controller.getAssignedAssignments(
                User.withUsername("gus").password("unused").authorities("ROLE_USER").build()).getBody();

        assertEquals(List.of(10L, 11L), listed.stream().map(dto -> ((AssignmentDto) dto).id).toList());
    }
}
