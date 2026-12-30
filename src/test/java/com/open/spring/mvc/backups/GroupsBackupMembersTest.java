package com.open.spring.mvc.backups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.open.spring.mvc.bathroom.TinkleJPARepository;
import com.open.spring.mvc.calendar.CalendarEventService;
import com.open.spring.mvc.groups.Groups;
import com.open.spring.mvc.groups.GroupsJpaRepository;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** The shutdown backup runs outside a transaction and must still save each group's members. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class GroupsBackupMembersTest {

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
            return Files.createTempFile("groups-backup-test", ".db");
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

    @Autowired private PersonJpaRepository people;
    @Autowired private GroupsJpaRepository groups;
    @TempDir Path folder;

    @Test
    void theGroupsBackupListsTheMembers() throws IOException {
        Person ada = people.save(new Person("ada@example.com", "ada", "password", "sid-ada", "Ada Lovelace", null,
                false, "ROLE_STUDENT"));
        Groups group = groups.save(new Groups("Robotics", "3", "CSA", new ArrayList<>()));
        group.setGroupMembers(new ArrayList<>(List.of(ada)));
        groups.save(group);
        // Built by hand, not as a bean: the bean would also back up when the test context closes
        BackupsController controller = new BackupsController();
        ReflectionTestUtils.setField(controller, "backupBasePath", folder.toString());
        ReflectionTestUtils.setField(controller, "maxBackupFiles", 3);
        ReflectionTestUtils.setField(controller, "calendarEventService", mock(CalendarEventService.class));
        ReflectionTestUtils.setField(controller, "tinkleRepository", mock(TinkleJPARepository.class));
        ReflectionTestUtils.setField(controller, "personRepository", mock(PersonJpaRepository.class));
        ReflectionTestUtils.setField(controller, "groupsRepository", groups);

        ReflectionTestUtils.invokeMethod(controller, "performSpecificEndpointBackups");

        Path saved = folder.resolve("groups");
        assertTrue(Files.isDirectory(saved), "a groups backup was written");
        try (Stream<Path> files = Files.list(saved)) {
            JsonNode backup = new ObjectMapper().readTree(files.findFirst().orElseThrow().toFile());
            assertEquals("ada", backup.get(0).get("members").get(0).get("uid").asText());
        }
    }
}
