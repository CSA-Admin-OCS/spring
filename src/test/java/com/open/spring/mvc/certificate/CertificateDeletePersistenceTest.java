package com.open.spring.mvc.certificate;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** DELETE /api/certificates/{id} against a real SQLite file, for a certificate that was already issued. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(CertificateController.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CertificateDeletePersistenceTest {

    private static final Path DATABASE = createDatabaseFile();

    @DynamicPropertySource
    static void sqlite(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + DATABASE + "?journal_mode=WAL");
        registry.add("spring.datasource.driver-class-name", () -> "org.sqlite.JDBC");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.community.dialect.SQLiteDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create");
    }

    private static Path createDatabaseFile() {
        try {
            return Files.createTempFile("certificate-test", ".db");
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

    @Autowired private CertificateController controller;
    @Autowired private CertificateRepository certificates;
    @Autowired private UserCertificateRepository issued;
    @Autowired private PersonJpaRepository people;

    @Test
    void deletingACertificateRemovesTheOnesIssuedFromItAndNoOthers() {
        Person hop = people.save(new Person("hop@example.com", "hop", "password", "sid-hop", "Hop Student", null, false, "ROLE_STUDENT"));
        Certificate deleted = certificates.save(new Certificate("Frontend", new ArrayList<>()));
        Certificate kept = certificates.save(new Certificate("Backend", new ArrayList<>()));
        issued.save(new UserCertificate(hop, deleted));
        issued.save(new UserCertificate(hop, kept));

        assertEquals(HttpStatus.NO_CONTENT, controller.deleteCertificate(deleted.getId()).getStatusCode());

        assertEquals(1, certificates.count());
        assertEquals(1, issued.count());
        assertEquals("Backend", issued.findByPersonId(hop.getId()).get(0).getCertificate().getTitle());
    }
}
