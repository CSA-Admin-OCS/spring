package com.open.spring.mvc.bathroom;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A student who asks twice must still be one request the teacher can approve or deny. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ApprovalRequestApiController.class)
class ApprovalDuplicateRequestTest {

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
            return Files.createTempFile("approval-test", ".db");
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

    @Autowired private ApprovalRequestApiController controller;
    @Autowired private ApprovalRequestJPARepository requests;

    private static ApprovalRequest request() {
        return new ApprovalRequest("teacher@example.com", "Ada Lovelace", null);
    }

    @Test
    void askingTwiceLeavesOneRequestTheTeacherCanDeny() {
        controller.sendApprovalRequest(request());
        controller.sendApprovalRequest(request());

        assertEquals(HttpStatus.OK, controller.denyRequest(request()).getStatusCode());
        assertEquals(0, requests.count());
    }

    @Test
    void duplicatesAlreadyInTheTableCanBeDenied() {
        requests.save(request());
        requests.save(request());

        assertEquals(HttpStatus.OK, controller.denyRequest(request()).getStatusCode());
        assertEquals(HttpStatus.OK, controller.denyRequest(request()).getStatusCode());
        assertEquals(0, requests.count());
    }
}
