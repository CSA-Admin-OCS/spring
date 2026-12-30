package com.open.spring.mvc.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** "Week of 1/4" has no year: it means the nearest January 4, also around New Year. */
class CalendarImportYearEndTest {

    @Test
    void aJanuaryWeekPostedInDecemberIsNextYear() {
        assertEquals(LocalDate.of(2027, 1, 4), CalendarImportMsg.weekStart("Week of 1/4", LocalDate.of(2026, 12, 30)));
    }

    @Test
    void aDecemberWeekPostedInJanuaryIsLastYear() {
        assertEquals(LocalDate.of(2026, 12, 28), CalendarImportMsg.weekStart("Week of 12/28", LocalDate.of(2027, 1, 2)));
    }

    @Test
    void theRestOfTheYearIsUnchanged() {
        assertEquals(LocalDate.of(2026, 11, 2), CalendarImportMsg.weekStart("Week of 11/2", LocalDate.of(2026, 10, 15)));
        assertEquals(LocalDate.of(2026, 8, 31), CalendarImportMsg.weekStart("Week of 8/31", LocalDate.of(2026, 10, 15)));
    }
}
