package com.open.spring.mvc.synergy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import com.open.spring.mvc.assignments.Assignment;
import com.open.spring.mvc.groups.GroupsJpaRepository;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.synergy.SynergyApiController.SynergyGradeRequestIdDto;

/** Rejecting a grade request is final: the request can't be accepted afterwards. */
class SynergyRejectedRequestTest {

    private final SynergyGradeRequestJpaRepository requests = mock(SynergyGradeRequestJpaRepository.class);
    private final SynergyGradeJpaRepository grades = mock(SynergyGradeJpaRepository.class);
    private final SynergyApiController controller = new SynergyApiController(mock(GroupsJpaRepository.class));
    private final SynergyGradeRequest request =
            new SynergyGradeRequest(new Assignment(), new Person(), new Person(), "please", 1.0);
    private final SynergyGradeRequestIdDto body = new SynergyGradeRequestIdDto();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "gradeRequestRepository", requests);
        ReflectionTestUtils.setField(controller, "gradeRepository", grades);
        ReflectionTestUtils.setField(body, "requestId", 7L);
        when(requests.findById(7L)).thenReturn(Optional.of(request));
    }

    @Test
    void aRejectedRequestCannotBeAccepted() {
        controller.rejectRequest(body);

        ResponseStatusException refused = assertThrows(ResponseStatusException.class, () -> controller.acceptRequest(body));

        assertEquals(400, refused.getStatusCode().value());
        assertEquals((short) 2, request.getStatus());
        verify(grades, never()).save(any());
    }

    @Test
    void aPendingRequestStillCan() {
        assertEquals(200, controller.acceptRequest(body).getStatusCode().value());
        verify(grades).save(any());
    }
}
