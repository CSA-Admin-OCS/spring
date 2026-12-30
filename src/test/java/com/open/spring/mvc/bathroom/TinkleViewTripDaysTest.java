package com.open.spring.mvc.bathroom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** The bathroom statistics page must list each trip under the day it happened. */
class TinkleViewTripDaysTest {

    @Test
    @SuppressWarnings("unchecked")
    void aTripThisWeekShowsEvenWhenTheStudentsFirstTripWasLongAgo() {
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate longAgo = monday.minusWeeks(10);
        Person student = new Person();
        student.setName("Ada Lovelace");
        student.setSid("1234567");
        Tinkle tinkle = new Tinkle(student, longAgo + " 08:00:00--" + longAgo + " 08:20:00,"
                + monday + " 09:00:00--" + monday + " 09:05:00");

        Person admin = new Person();
        admin.setRoles(List.of("ROLE_ADMIN"));
        PersonJpaRepository people = mock(PersonJpaRepository.class);
        when(people.findByUid("toby")).thenReturn(admin);
        TinkleJPARepository tinkles = mock(TinkleJPARepository.class);
        when(tinkles.findAll()).thenReturn(List.of(tinkle));
        TinkleViewController controller = new TinkleViewController();
        ReflectionTestUtils.setField(controller, "tinkleRepository", tinkles);
        ReflectionTestUtils.setField(controller, "personRepository", people);
        ReflectionTestUtils.setField(controller, "tinkleStatisticsService", new TinkleStatisticsService());

        ExtendedModelMap model = new ExtendedModelMap();
        assertEquals("tinkle-view", controller.showTinkleView(model,
                User.withUsername("toby").password("x").authorities("ROLE_ADMIN").build(),
                new RedirectAttributesModelMap()));

        List<TinkleViewController.WeekdayData> weekdays =
                (List<TinkleViewController.WeekdayData>) model.get("weekdays");
        assertEquals(1, weekdays.get(0).getEntries().size());
        assertEquals("09:00--09:05", weekdays.get(0).getEntries().get(0).get("timeIn"));
        assertEquals("00:05:00", weekdays.get(0).getEntries().get(0).get("duration"));
    }
}
