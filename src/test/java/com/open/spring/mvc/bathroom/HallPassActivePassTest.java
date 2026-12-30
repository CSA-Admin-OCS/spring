package com.open.spring.mvc.bathroom;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Requesting a second hall pass must not leave the student unable to load or check in either one. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(HallPassService.class)
class HallPassActivePassTest {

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
            return Files.createTempFile("hall-pass-test", ".db");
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

    @Autowired private HallPassService service;
    @Autowired private HallPassJpaRepository passes;

    @Test
    void aSecondRequestKeepsTheOpenPassAndItCanBeCheckedIn() {
        HallPass first = service.requestPass(1L, 2, "Bathroom", "ada");
        HallPass second = service.requestPass(1L, 2, "Bathroom", "ada");

        assertEquals(first.getId(), second.getId());
        assertEquals(first.getId(), service.getActivePassForUser("ada").getId());
        assertTrue(service.checkoutPass("ada"));
        assertNull(service.getActivePassForUser("ada"));
    }

    @Test
    void aStudentWhoAlreadyHasTwoOpenPassesCanCheckIn() {
        for (int i = 0; i < 2; i++) {
            HallPass pass = new HallPass();
            pass.setPersonId("grace");
            pass.setTeacher_id(1L);
            passes.save(pass);
        }

        assertDoesNotThrow(() -> service.getActivePassForUser("grace"));
        assertTrue(service.checkoutPass("grace"));
        assertNull(service.getActivePassForUser("grace"));
    }
}
