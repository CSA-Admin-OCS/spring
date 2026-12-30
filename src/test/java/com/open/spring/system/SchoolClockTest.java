package com.open.spring.system;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SchoolClockTest {

    @Test
    void theDayIsTheSchoolsWhenItIsAlreadyTomorrowInUtc() {
        Instant sevenPmInCalifornia = Instant.parse("2027-01-15T03:00:00Z");
        assertEquals(LocalDate.of(2027, 1, 14), new SchoolClock(Clock.fixed(sevenPmInCalifornia, ZoneId.of("America/Los_Angeles"))).today());
    }

    @Test
    void theZoneIsReadFromTheSetting() {
        new ApplicationContextRunner().withBean(SchoolClock.class).withPropertyValues("school.time-zone=Pacific/Kiritimati")
                .run(context -> assertEquals(LocalDate.now(ZoneId.of("Pacific/Kiritimati")), context.getBean(SchoolClock.class).today()));
    }
}
