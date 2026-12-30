package com.open.spring.mvc.assignments;

import static com.open.spring.mvc.assignments.AssignmentCreatorFixtures.student;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;
import com.open.spring.system.SchoolClock;

class UpcomingAssignmentApiRestControllerTest {

    private final UpcomingAssignmentService service = mock(UpcomingAssignmentService.class);
    private final PersonJpaRepository personRepo = mock(PersonJpaRepository.class);
    private final UpcomingAssignmentApiRestController controller = new UpcomingAssignmentApiRestController(service, personRepo,
            new SchoolClock(Clock.fixed(Instant.parse("2027-01-15T03:00:00Z"), ZoneId.of("America/Los_Angeles"))));

    @Test
    void readsTheSignedInPersonsListWithDaysKeptInRange() {
        Person hop = student(5L, "hop");
        when(personRepo.findByUid("hop")).thenReturn(hop);
        UserDetails login = User.withUsername("hop").password("unused").authorities("ROLE_STUDENT").build();

        ResponseEntity<?> response = controller.upcoming(1000, login);
        assertEquals(200, response.getStatusCode().value());
        assertEquals("no-store", response.getHeaders().getCacheControl());
        verify(service).upcoming(eq(hop), eq(LocalDate.of(2027, 1, 14)), eq(UpcomingAssignmentApiRestController.MAX_DAYS));

        controller.upcoming(-3, login);
        verify(service).upcoming(eq(hop), eq(LocalDate.of(2027, 1, 14)), eq(0));
    }

    @Test
    void aSignedOutCallerIsRefused() {
        assertEquals(401, controller.upcoming(14, null).getStatusCode().value());
        verifyNoInteractions(service);
    }
}
