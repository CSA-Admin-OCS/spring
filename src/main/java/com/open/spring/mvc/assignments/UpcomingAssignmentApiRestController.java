package com.open.spring.mvc.assignments;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.open.spring.mvc.person.PersonJpaRepository;
import com.open.spring.system.SchoolClock;

import lombok.RequiredArgsConstructor;

/** The signed-in person's own due list. It takes no person id, so nobody can read another person's. */
@RestController
@RequestMapping("/api/assignments")
@RequiredArgsConstructor
public class UpcomingAssignmentApiRestController {

    static final int MAX_DAYS = 60;

    private final UpcomingAssignmentService upcomingAssignmentService;
    private final PersonJpaRepository personRepo;
    private final SchoolClock schoolClock;

    /** @param days how far ahead to look, from 0 (today only) to {@link #MAX_DAYS}; outside that, the nearest end */
    @GetMapping("/upcoming")
    public ResponseEntity<?> upcoming(@RequestParam(defaultValue = "14") int days,
            @AuthenticationPrincipal UserDetails userDetails) {
        return GradingResponse.signedIn(personRepo, userDetails, person -> ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(upcomingAssignmentService.upcoming(person, schoolClock.today(), Math.clamp(days, 0, MAX_DAYS))));
    }
}
