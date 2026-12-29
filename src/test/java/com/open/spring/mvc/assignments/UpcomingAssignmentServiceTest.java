package com.open.spring.mvc.assignments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.open.spring.mvc.assignments.UpcomingAssignmentService.UpcomingAssignment;
import com.open.spring.mvc.groups.CourseGroupProperties;
import com.open.spring.mvc.groups.Groups;
import com.open.spring.mvc.groups.GroupsJpaRepository;
import com.open.spring.mvc.groups.Submitter;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;
import com.open.spring.mvc.person.PersonRole;
import com.open.spring.mvc.person.PersonRoleJpaRepository;

/** What is due soon for one person, against a real SQLite database. Each write commits, as in production. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({UpcomingAssignmentService.class, AssignmentCourseSyncService.class, SubmissionGradingService.class,
        AssignmentAuthorizationService.class, UpcomingAssignmentServiceTest.Courses.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UpcomingAssignmentServiceTest {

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
            return Files.createTempFile("upcoming-test", ".db");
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

    @TestConfiguration
    static class Courses {
        @Bean
        CourseGroupProperties courseGroupProperties() {
            CourseGroupProperties courses = new CourseGroupProperties();
            courses.setClassGroups(List.of("CSA", "CSP"));
            return courses;
        }
    }

    @Autowired private UpcomingAssignmentService service;
    @Autowired private SubmissionGradingService gradingService;
    @Autowired private AssignmentJpaRepository assignmentRepo;
    @Autowired private AssignmentSubmissionJPA submissionRepo;
    @Autowired private SubmissionGradeEventJpaRepository eventRepo;
    @Autowired private TransactionTemplate transactions;
    @Autowired private GroupsJpaRepository groupsRepo;
    @Autowired private PersonJpaRepository personRepo;
    @Autowired private PersonRoleJpaRepository roleRepo;

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 15);

    private Person alex;
    private Person blake;
    private Groups csa;
    private Groups csp;

    @BeforeEach
    void setUp() {
        eventRepo.deleteAll();
        submissionRepo.deleteAll();
        assignmentRepo.deleteAll();
        alex = account("alex", "Alex Student", "ROLE_STUDENT");
        blake = account("blake", "Blake Student", "ROLE_STUDENT");
        csa = group("CSA", alex, blake);
        csp = group("CSP", blake);
    }

    private Person account(String uid, String name, String role) {
        Person existing = personRepo.findByUid(uid);
        if (existing != null) {
            return existing;
        }
        if (roleRepo.findByName(role) == null) {
            roleRepo.save(new PersonRole(role));
        }
        return personRepo.save(new Person(uid + "@example.com", uid, "password", "sid-" + uid, name, null, false, role));
    }

    private Groups group(String name, Person... members) {
        return groupsRepo.findByName(name).orElseGet(() -> {
            // Saved empty first: a new group persists its members, and these people already exist.
            Groups group = groupsRepo.save(new Groups(name, "1", name, new ArrayList<>()));
            group.getGroupMembers().addAll(List.of(members));
            return groupsRepo.save(group);
        });
    }

    private Assignment assignment(String name, String dueDate, Groups... courses) {
        Assignment assignment = new Assignment(name, "auto-created", null, 1.0, dueDate, "link");
        assignment.getCourseGroups().addAll(List.of(courses));
        return assignmentRepo.save(assignment);
    }

    private void submit(Assignment assignment, Submitter submitter, Person by) {
        Map<String, Object> content = new HashMap<>(Map.of("type", "link", "url", "https://example.com", "notes", ""));
        gradingService.submit(new AssignmentSubmission(assignment, submitter, content, "work", false), by);
    }

    private List<String> names(Person person, int days) {
        return service.upcoming(person, TODAY, days).stream().map(UpcomingAssignment::name).toList();
    }

    @Test
    void listsTheCoursesOpenWorkInDueOrderInBothDateFormats() {
        assignment("In two weeks", "01/29/2027", csa);
        assignment("Too far", "01/30/2027", csa);
        assignment("Tracker date", "2027-01-16", csa);
        assignment("Today", "1/15/2027", csa);
        assignment("Other course", "01/16/2027", csp);
        assignment("No date", "soon", csa);
        assignment("No course", "01/16/2027");
        Assignment closed = assignment("Closed", "01/16/2027", csa);
        transactions.executeWithoutResult(tx -> assignmentRepo.markClosed(closed.getId(), LocalDateTime.now(), 1L));

        assertEquals(List.of("Today", "Tracker date", "In two weeks"), names(alex, 14));
        assertEquals(List.of("Today"), names(alex, 0));
    }

    @Test
    void overdueWorkStaysForAWeekUntilItIsHandedIn() {
        Assignment late = assignment("Late", "01/08/2027", csa);
        assignment("Long gone", "01/07/2027", csa);

        UpcomingAssignment listed = service.upcoming(alex, TODAY, 14).get(0);
        assertEquals("Late", listed.name());
        assertTrue(listed.overdue());
        assertEquals(1, service.upcoming(alex, TODAY, 14).size());

        submit(late, alex, alex);
        assertEquals(List.of(), names(alex, 14));
        assertEquals(List.of("Late"), names(blake, 14));
    }

    @Test
    void submittedCoversOwnAndGroupWorkAndNotAClassmates() {
        Assignment own = assignment("Own", "01/16/2027", csa);
        Assignment team = assignment("Team", "01/17/2027", csa);
        submit(own, alex, alex);
        submit(team, group("Team A", alex), alex);

        assertEquals(List.of(true, true), submitted(alex));
        assertEquals(List.of(false, false), submitted(blake));
    }

    @Test
    void anAssignmentInTwoOfThePersonsCoursesIsListedOnce() {
        assignment("Shared", "01/16/2027", csa, csp);

        List<UpcomingAssignment> upcoming = service.upcoming(blake, TODAY, 14);
        assertEquals(1, upcoming.size());
        assertEquals(List.of("CSA", "CSP"), upcoming.get(0).courses());
        assertEquals(LocalDate.of(2027, 1, 16), upcoming.get(0).dueDate());
    }

    private List<Boolean> submitted(Person person) {
        return service.upcoming(person, TODAY, 14).stream().map(UpcomingAssignment::submitted).toList();
    }
}
