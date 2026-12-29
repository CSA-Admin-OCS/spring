package com.open.spring.mvc.backups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.open.spring.mvc.bathroom.TinkleJPARepository;
import com.open.spring.mvc.calendar.CalendarEventEntity;
import com.open.spring.mvc.calendar.CalendarEventService;
import com.open.spring.mvc.groups.GroupsJpaRepository;
import com.open.spring.mvc.person.PersonJpaRepository;

/** Backups must be able to write dates. */
class BackupDateColumnsTest {

    @TempDir Path folder;

    @Test
    void theShutdownBackupSavesCalendarEvents() throws IOException {
        CalendarEventService calendar = mock(CalendarEventService.class);
        when(calendar.getAllEvents()).thenReturn(List.of(
                new CalendarEventEntity(LocalDate.of(2026, 3, 2), "Quiz", "Unit 5", "event", "P1")));
        BackupsController controller = new BackupsController();
        ReflectionTestUtils.setField(controller, "backupBasePath", folder.toString());
        ReflectionTestUtils.setField(controller, "maxBackupFiles", 3);
        ReflectionTestUtils.setField(controller, "calendarEventService", calendar);
        ReflectionTestUtils.setField(controller, "tinkleRepository", mock(TinkleJPARepository.class));
        ReflectionTestUtils.setField(controller, "personRepository", mock(PersonJpaRepository.class));
        ReflectionTestUtils.setField(controller, "groupsRepository", mock(GroupsJpaRepository.class));

        ReflectionTestUtils.invokeMethod(controller, "performSpecificEndpointBackups");

        Path saved = folder.resolve("calendar");
        assertEquals(true, Files.isDirectory(saved), "a calendar backup was written");
        try (Stream<Path> files = Files.list(saved)) {
            JsonNode events = new ObjectMapper().readTree(files.findFirst().orElseThrow().toFile());
            assertEquals("2026-03-02", events.get(0).get("date").asText());
        }
    }

    @Test
    void theFullExportCanWriteADatetimeColumn() throws Exception {
        ObjectMapper mapper = (ObjectMapper) ReflectionTestUtils.getField(new BackupsController(), "objectMapper");

        assertEquals("{\"created_at\":\"2026-03-02T08:00:00\"}",
                mapper.writeValueAsString(Map.of("created_at", LocalDateTime.of(2026, 3, 2, 8, 0))));
    }
}
