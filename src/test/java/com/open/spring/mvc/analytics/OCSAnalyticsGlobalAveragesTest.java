package com.open.spring.mvc.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** The global averages count the same sessions as the per-user averages in OCSAnalyticsRepository. */
class OCSAnalyticsGlobalAveragesTest {

    @Test
    void sessionsWithNothingMeasuredDoNotPullTheAveragesDown() {
        OCSAnalytics quiz = new OCSAnalytics();
        quiz.setQuestionsAnswered(10);
        quiz.setAccuracyPercentage(80.0);
        quiz.setInteractionPercentage(60.0);
        OCSAnalytics allWrong = new OCSAnalytics();
        allWrong.setQuestionsAnswered(5);
        allWrong.setAccuracyPercentage(0.0);
        OCSAnalytics readingOnly = new OCSAnalytics();
        OCSAnalytics alsoReadingOnly = new OCSAnalytics();

        Map<?, ?> stats = globalStats(List.of(quiz, allWrong, readingOnly, alsoReadingOnly));

        // An answered quiz with every answer wrong still counts as 0%.
        assertEquals(40.0, stats.get("globalAverageAccuracy"));
        assertEquals(60.0, stats.get("globalAverageInteraction"));
        assertEquals(4, stats.get("totalAnalyticsRecords"));
    }

    @Test
    void noMeasuredSessionsIsZero() {
        Map<?, ?> stats = globalStats(List.of(new OCSAnalytics()));

        assertEquals(0.0, stats.get("globalAverageAccuracy"));
        assertEquals(0.0, stats.get("globalAverageInteraction"));
    }

    private static Map<?, ?> globalStats(List<OCSAnalytics> sessions) {
        Person admin = new Person();
        admin.setUid("toby");
        admin.setRoles(List.of("ROLE_ADMIN"));
        PersonJpaRepository people = mock(PersonJpaRepository.class);
        when(people.findByUid("toby")).thenReturn(admin);
        OCSAnalyticsRepository analytics = mock(OCSAnalyticsRepository.class);
        when(analytics.findAll()).thenReturn(sessions);
        OCSAnalyticsController controller = new OCSAnalyticsController();
        ReflectionTestUtils.setField(controller, "personRepository", people);
        ReflectionTestUtils.setField(controller, "analyticsRepository", analytics);

        return (Map<?, ?>) controller.getGlobalStats(
                User.withUsername("toby").password("unused").authorities("ROLE_ADMIN").build()).getBody();
    }
}
