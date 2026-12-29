package com.open.spring.mvc.assignments;

import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.open.spring.mvc.person.PersonJpaRepository;

import lombok.RequiredArgsConstructor;

/** The signed-in person's own due list. It takes no person id, so nobody can read another person's. */
@RestController
@RequestMapping("/api/assignments")
@RequiredArgsConstructor
public class UpcomingAssignmentApiRestController {

    static final int MAX_DAYS = 60;

    /** The school's clock, so "today" does not change at 4 pm on a server that runs in UTC. */
    private static final ZoneId SCHOOL_ZONE = ZoneId.of("America/Los_Angeles");

    private final UpcomingAssignmentService upcomingAssignmentService;
    private final PersonJpaRepository personRepo;

    /** @param days how far ahead to look, from 0 (today only) to {@link #MAX_DAYS}; outside that, the nearest end */
    @GetMapping("/upcoming")
    public ResponseEntity<?> upcoming(@RequestParam(defaultValue = "14") int days,
            @AuthenticationPrincipal UserDetails userDetails) {
        return GradingResponse.signedIn(personRepo, userDetails, person -> ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(upcomingAssignmentService.upcoming(person, LocalDate.now(SCHOOL_ZONE), Math.clamp(days, 0, MAX_DAYS))));
    }
}
