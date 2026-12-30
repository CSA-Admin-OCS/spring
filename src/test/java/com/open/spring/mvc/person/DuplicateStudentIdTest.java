package com.open.spring.mvc.person;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** One student id, one account: PersonJpaRepository.findBySid expects at most one. FAKE TEST DATA. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PersonDetailsService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DuplicateStudentIdTest {

    private static final String TAKEN = "1234567";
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
            return Files.createTempFile("student-id-test", ".db");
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

    @Autowired private PersonDetailsService service;
    @Autowired private PersonJpaRepository people;
    @Autowired private PersonRoleJpaRepository roles;
    @MockitoBean private PasswordEncoder passwordEncoder;

    private final PersonApiController controller = new PersonApiController();
    private Person other;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(any())).thenReturn("fake-hash");
        people.deleteAll();
        if (roles.findByName("ROLE_USER") == null) {
            roles.save(new PersonRole("ROLE_USER"));
        }
        ReflectionTestUtils.setField(controller, "repository", people);
        ReflectionTestUtils.setField(controller, "personDetailsService", service);
        assertEquals(200, signUp("fake-first", TAKEN).getStatusCode().value());
        assertEquals(200, signUp("fake-other", "7654321").getStatusCode().value());
        other = people.findByUid("fake-other");
    }

    private ResponseEntity<Object> signUp(String uid, String sid) {
        PersonApiController.PersonDto dto = new PersonApiController.PersonDto();
        ReflectionTestUtils.setField(dto, "uid", uid);
        ReflectionTestUtils.setField(dto, "email", uid + "@example.com");
        ReflectionTestUtils.setField(dto, "name", "Fake Test");
        ReflectionTestUtils.setField(dto, "password", "Fakepass1!");
        ReflectionTestUtils.setField(dto, "sid", sid);
        return controller.postPerson(dto);
    }

    private static PersonApiController.PersonDto sidChange(String sid) {
        PersonApiController.PersonDto dto = new PersonApiController.PersonDto();
        ReflectionTestUtils.setField(dto, "sid", sid);
        return dto;
    }

    private static Authentication signedIn(String uid, String role) {
        User user = new User(uid, "not-used", AuthorityUtils.createAuthorityList(role));
        return new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    }

    @Test
    void signingUpWithATakenIdIsRefused() {
        assertEquals(409, signUp("fake-second", TAKEN).getStatusCode().value());
        assertEquals("fake-first", people.findBySid(TAKEN).getUid());
    }

    @Test
    void changingYourIdToATakenOneIsRefused() {
        assertEquals(409, controller.updatePerson(signedIn("fake-other", "ROLE_USER"), sidChange(TAKEN)).getStatusCode().value());
        assertEquals("fake-first", people.findBySid(TAKEN).getUid());
    }

    @Test
    void anAdminCannotGiveATakenIdEither() {
        assertEquals(409, controller.updatePerson(signedIn("fake-first", "ROLE_ADMIN"), other.getId(), sidChange(TAKEN))
                .getStatusCode().value());
        assertEquals("fake-first", people.findBySid(TAKEN).getUid());
    }

    @Test
    void aFreeIdOrNoIdIsStillAccepted() {
        assertEquals(200, controller.updatePerson(signedIn("fake-other", "ROLE_USER"), sidChange("1111111")).getStatusCode().value());
        assertEquals(200, signUp("fake-blank1", "").getStatusCode().value());
        assertEquals(200, signUp("fake-blank2", "").getStatusCode().value());
    }
}
