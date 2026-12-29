package com.open.spring.mvc.assignments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.open.spring.mvc.groups.Groups;
import com.open.spring.mvc.groups.GroupsJpaRepository;
import com.open.spring.mvc.groups.Submitter;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** POST /api/assignments/randomizeGraders/{id} for group submissions, against a real SQLite file. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RandomizeGradersPersistenceTest {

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
            return Files.createTempFile("randomize-graders-test", ".db");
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

    @Autowired private AssignmentJpaRepository assignmentRepo;
    @Autowired private AssignmentSubmissionJPA submissionRepo;
    @Autowired private PersonJpaRepository personRepo;
    @Autowired private GroupsJpaRepository groupRepo;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void groupsGradeEachOthersSubmissions() {
        person("tess", "ROLE_TEACHER");
        Groups red = group("Red", person("ada", "ROLE_STUDENT"), person("bob", "ROLE_STUDENT"));
        Groups blue = group("Blue", person("cy", "ROLE_STUDENT"), person("dee", "ROLE_STUDENT"));
        Assignment project = assignmentRepo.save(new Assignment("Project", "homework", "", 1.0, "10/25/2026"));
        Long redWork = submit(project, red);
        Long blueWork = submit(project, blue);

        AssignmentsApiController controller = new AssignmentsApiController();
        ReflectionTestUtils.setField(controller, "assignmentRepo", assignmentRepo);
        ReflectionTestUtils.setField(controller, "submissionRepo", submissionRepo);
        ReflectionTestUtils.setField(controller, "personRepo", personRepo);
        ReflectionTestUtils.setField(controller, "assignmentAuthorizationService", new AssignmentAuthorizationService());
        UserDetails tess = User.withUsername("tess").password("unused").authorities("ROLE_TEACHER").build();
        // the endpoint is @Transactional
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        ResponseEntity<?> response = transaction.execute(status -> controller.randomizePeerGraders(project.getId(), tess));
        assertEquals(200, response.getStatusCode().value());

        transaction.executeWithoutResult(status -> {
            assertEquals(Set.of("cy", "dee"), graders(redWork));
            assertEquals(Set.of("ada", "bob"), graders(blueWork));
            assertEquals(2, groupRepo.findById(red.getId()).orElseThrow().getGroupMembers().size());
        });
    }

    private Set<String> graders(Long submissionId) {
        return submissionRepo.findById(submissionId).orElseThrow().getAssignedGraders().stream()
                .map(Person::getUid).collect(Collectors.toSet());
    }

    private Person person(String uid, String role) {
        return personRepo.save(new Person(uid + "@example.com", uid, "password", "sid-" + uid, uid, null, false, role));
    }

    private Groups group(String name, Person... members) {
        Groups group = new Groups();
        group.setName(name);
        // saved first: persisting a new group cascades to its members, who already exist
        Groups saved = groupRepo.save(group);
        saved.setGroupMembers(new ArrayList<>(List.of(members)));
        return groupRepo.save(saved);
    }

    private Long submit(Assignment assignment, Submitter submitter) {
        return submissionRepo.save(new AssignmentSubmission(assignment, submitter,
                Map.of("type", "link", "url", "https://example.com"), "work", false)).getId();
    }
}
