package com.open.spring.mvc.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** A break moves its day's events to the next school day, so never onto a weekend. */
class BreakMovesToSchoolDayTest {

    private static final LocalDate THURSDAY = LocalDate.of(2027, 1, 14);
    private static final LocalDate FRIDAY = THURSDAY.plusDays(1);
    private static final LocalDate MONDAY = FRIDAY.plusDays(3);

    private final CalendarEventJpaRepository events = mock(CalendarEventJpaRepository.class);
    private final CalendarEventService service = new CalendarEventService();

    private LocalDate movedTo(LocalDate breakDay) {
        ReflectionTestUtils.setField(service, "calendarEventRepository", events);
        CalendarEventEntity event = new CalendarEventEntity(breakDay, "Sprint review", "", "event", "CSA");
        when(events.findByDate(breakDay)).thenReturn(List.of(event));
        when(events.save(any())).thenAnswer(call -> call.getArgument(0));
        service.createBreak(breakDay, "Break", "", true);
        return event.getDate();
    }

    @Test
    void aFridayBreakMovesEventsToMonday() {
        assertEquals(MONDAY, movedTo(FRIDAY));
    }

    @Test
    void aThursdayBreakMovesEventsToFriday() {
        assertEquals(FRIDAY, movedTo(THURSDAY));
    }
}
