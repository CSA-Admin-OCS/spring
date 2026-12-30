package com.open.spring.mvc.person;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.AutoConfigureDataJpa;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.open.spring.mvc.extract.ImportationViewController;
import com.open.spring.security.ActiveSessions;
import com.open.spring.security.CookieFactory;
import com.open.spring.security.JwtAuthenticationEntryPoint;
import com.open.spring.security.JwtRequestFilter;
import com.open.spring.security.JwtTokenUtil;
import com.open.spring.security.MvcSecurityConfig;
import com.open.spring.security.RateLimitFilter;
import com.open.spring.security.SecurityConfig;

/**
 * The portal's sign-up form, its Update Info form and the admin import also keep to one account per student id.
 * Real controllers, templates, security filters and SQLite. FAKE TEST DATA: the accounts are made up.
 */
@WebMvcTest(controllers = {PersonViewController.class, ImportationViewController.class})
@AutoConfigureDataJpa
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SecurityConfig.class, MvcSecurityConfig.class, CookieFactory.class, JwtAuthenticationEntryPoint.class,
        JwtRequestFilter.class, RateLimitFilter.class, ActiveSessions.class, PersonDetailsService.class})
@TestPropertySource(properties = "person.default-password=not-used")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DuplicateStudentIdFormsTest {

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
            return Files.createTempFile("student-id-forms-test", ".db");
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

    @Autowired private MockMvc mvc;
    @Autowired private PersonJpaRepository people;
    @Autowired private PersonRoleJpaRepository roles;
    @MockitoBean private PasswordEncoder passwordEncoder;
    @MockitoBean private JwtTokenUtil jwtTokenUtil;

    private Long otherId;

    @BeforeEach
    void setUp() {
        people.deleteAll();
        for (String role : List.of("ROLE_USER", "ROLE_STUDENT")) {
            if (roles.findByName(role) == null) {
                roles.save(new PersonRole(role));
            }
        }
        when(passwordEncoder.encode(any())).thenReturn("fake-hash");
        add("fake-first", TAKEN, "ROLE_USER");
        otherId = add("fake-other", "7654321", "ROLE_USER");
        add("fake-admin", "", "ROLE_ADMIN");
    }

    private Long add(String uid, String sid, String role) {
        return people.save(new Person(uid + "@example.com", uid, "fake-hash", sid, "Fake Test", null, false, role)).getId();
    }

    private static MockHttpServletRequestBuilder signedIn(MockHttpServletRequestBuilder request, String uid, String role) {
        User user = new User(uid, "not-used", AuthorityUtils.createAuthorityList(role));
        return request.sessionAttr(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities())));
    }

    private ResultActions signUp(String uid, String sid) throws Exception {
        return mvc.perform(post("/mvc/person/create").param("uid", uid).param("name", "Fake New")
                .param("email", uid + "@example.com").param("password", "Fakepass1!").param("sid", sid));
    }

    private ResultActions updateOther(String actor, String role, String sid) throws Exception {
        return mvc.perform(signedIn(post("/mvc/person/update"), actor, role).param("uid", "fake-other")
                .param("name", "Fake Renamed").param("email", "fake-other@example.com").param("sid", sid));
    }

    private ResultActions importJson(String path, String json) throws Exception {
        // The import first compares with the seed accounts, which are read from .env
        try (MockedStatic<Person> seeds = mockStatic(Person.class, CALLS_REAL_METHODS)) {
            seeds.when(() -> Person.init(any())).thenReturn(new Person[0]);
            return mvc.perform(signedIn(post("/mvc/import/" + path), "fake-admin", "ROLE_ADMIN")
                    .contentType(MediaType.APPLICATION_JSON).content(json));
        }
    }

    private static String person(String uid, String sid) {
        return "{\"uid\":\"%s\",\"email\":\"%s@example.com\",\"name\":\"Fake Import\",\"password\":\"Fakepass1!\",\"sid\":\"%s\",\"kasmServerNeeded\":false}"
                .formatted(uid, uid, sid);
    }

    private long holders(String sid) {
        return people.findAll().stream().filter(person -> sid.equals(person.getSid())).count();
    }

    @Test
    void theSignUpFormRefusesATakenIdAndSaysWhy() throws Exception {
        signUp("fake-new", TAKEN).andExpect(status().isOk())
                .andExpect(content().string(containsString("Another account already has this student ID")));
        assertFalse(people.existsByUid("fake-new"));
    }

    @Test
    void theSignUpFormAcceptsAFreeOrBlankId() throws Exception {
        signUp("fake-new", "1111111").andExpect(redirectedUrl("/mvc/person/read"));
        signUp("fake-blank1", "").andExpect(redirectedUrl("/mvc/person/read"));
        signUp("fake-blank2", "").andExpect(redirectedUrl("/mvc/person/read"));
    }

    @Test
    void theUpdateFormRefusesATakenIdAndChangesNothing() throws Exception {
        updateOther("fake-other", "ROLE_USER", TAKEN).andExpect(redirectedUrl("/mvc/person/update/user?error=sid-taken"));
        updateOther("fake-admin", "ROLE_ADMIN", TAKEN)
                .andExpect(redirectedUrl("/mvc/person/update/" + otherId + "?error=sid-taken"));
        Person other = people.findByUid("fake-other");
        assertEquals("7654321", other.getSid());
        assertEquals("Fake Test", other.getName());
        mvc.perform(signedIn(get("/mvc/person/update/user").param("error", "sid-taken"), "fake-other", "ROLE_USER"))
                .andExpect(content().string(containsString("Another account already has this student ID")));
    }

    @Test
    void theUpdateFormStillSavesWithYourOwnOrAFreeId() throws Exception {
        updateOther("fake-other", "ROLE_USER", "7654321").andExpect(redirectedUrl("/mvc/person/read"));
        assertEquals("Fake Renamed", people.findByUid("fake-other").getName());
        updateOther("fake-other", "ROLE_USER", "2222222").andExpect(redirectedUrl("/mvc/person/read"));
        assertEquals("2222222", people.findByUid("fake-other").getSid());
    }

    @Test
    void importingOnePersonRefusesATakenId() throws Exception {
        importJson("person", person("fake-new", TAKEN)).andExpect(status().isConflict());
        importJson("person/" + otherId, person("fake-other", TAKEN)).andExpect(status().isConflict());
        assertEquals(1, holders(TAKEN));
        assertEquals("Fake Test", people.findByUid("fake-other").getName());
    }

    @Test
    void importingManySkipsAndNamesTheDuplicates() throws Exception {
        String people3 = "[" + String.join(",", person("fake-a", TAKEN), person("fake-b", "3333333"),
                person("fake-c", "3333333"), person("fake-d", "")) + "]";
        importJson("all/person", people3).andExpect(status().isOk())
                .andExpect(content().string(containsString("same student ID: fake-a, fake-c")));
        assertEquals(1, holders(TAKEN));
        assertEquals(1, holders("3333333"));
        assertTrue(people.existsByUid("fake-d"));
    }
}
