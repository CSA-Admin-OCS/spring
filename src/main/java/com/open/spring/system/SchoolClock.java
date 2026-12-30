package com.open.spring.system;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * What day it is at the school (school.time-zone in application.properties). The Docker image runs in UTC, where
 * LocalDate.now() is already tomorrow from 4 or 5 pm in California.
 */
@Component
public class SchoolClock {

    private final Clock clock;

    @Autowired
    public SchoolClock(@Value("${school.time-zone}") ZoneId zone) {
        this(Clock.system(zone));
    }

    public SchoolClock(Clock clock) {
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }
}
