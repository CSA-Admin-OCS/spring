package com.open.spring.mvc.sprintDates;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.open.spring.mvc.calendar.CalendarEventEntity;
import com.open.spring.mvc.calendar.CalendarEventJpaRepository;

/** A refused PUT /api/sprint-dates leaves the sprint and its calendar events as they were. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SprintDateApiController.class, SprintDateService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SprintDateUpdateRollbackTest {

    private static final Path DATABASE = createDatabaseFile();

    @DynamicPropertySource
    static void sqlite(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + DATABASE + "?journal_mode=WAL&busy_timeout=5000");
        registry.add("spring.datasource.driver-class-name", () -> "org.sqlite.JDBC");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.community.dialect.SQLiteDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create");
    }

    private static Path createDatabaseFile() {
        try {
            return Files.createTempFile("sprint-date-test", ".db");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void deleteDatabase() throws IOException {
        Files.deleteIfExists(DATABASE);
        Files.deleteIfExists(Path.of(DATABASE + "-wal"));
        Files.deleteIfExists(Path.of(DATABASE + "-shm"));
    }

    @Autowired private SprintDateApiController controller;
    @Autowired private SprintDateJpaRepository sprints;
    @Autowired private CalendarEventJpaRepository events;

    @BeforeEach
    void setUp() {
        sprints.deleteAll();
        events.deleteAll();
        assertEquals(201, put("2027-01-04", "2027-01-17").getStatusCode().value());
        assertEquals(4, events.count()); // start, end and two weeks
    }

    private ResponseEntity<Object> put(String start, String end) {
        SprintDateApiController.SprintDateDto dto = new SprintDateApiController.SprintDateDto();
        dto.setStartDate(start);
        dto.setEndDate(end);
        dto.setStartWeek(1);
        dto.setEndWeek(2);
        return controller.updateSprintDate(null, "csa", "S1", dto);
    }

    private void assertNothingChanged(List<Long> eventIds) {
        SprintDate sprint = sprints.findByCourseAndSprintKey("csa", "S1").orElseThrow();
        assertEquals(LocalDate.of(2027, 1, 4), sprint.getStartDate());
        assertEquals(LocalDate.of(2027, 1, 17), sprint.getEndDate());
        assertEquals(eventIds, events.findAll().stream().map(CalendarEventEntity::getId).toList());
    }

    @Test
    void datesInTheWrongOrderChangeNothing() {
        List<Long> before = events.findAll().stream().map(CalendarEventEntity::getId).toList();
        assertEquals(400, put("2027-02-10", "2027-02-01").getStatusCode().value());
        assertNothingChanged(before);
    }

    @Test
    void anUnreadableDateChangesNothing() {
        List<Long> before = events.findAll().stream().map(CalendarEventEntity::getId).toList();
        assertEquals(500, put("2027-01-05", "soon").getStatusCode().value());
        assertNothingChanged(before);
    }

    @Test
    void aValidChangeStillReplacesTheEvents() {
        assertEquals(200, put("2027-01-11", "2027-01-24").getStatusCode().value());
        assertEquals(4, events.count());
    }
}
