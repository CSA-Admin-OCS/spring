package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

/** A new group can't take a class group's name in any casing, as a rename already can't. FAKE TEST DATA. */
class ClassGroupNameOnCreateTest {

    private final GroupsJpaRepository groups = mock(GroupsJpaRepository.class);
    private final GroupsApiController controller = new GroupsApiController();

    @BeforeEach
    void setUp() {
        PersonJpaRepository people = mock(PersonJpaRepository.class);
        CourseGroupProperties courses = mock(CourseGroupProperties.class);
        when(courses.getGroupNames()).thenReturn(List.of("CSA", "CSP"));
        ClassGroupMembershipService classGroups = new ClassGroupMembershipService(groups, people, courses);
        ReflectionTestUtils.setField(controller, "groupsRepository", groups);
        ReflectionTestUtils.setField(controller, "personRepository", people);
        ReflectionTestUtils.setField(controller, "groupChatService", mock(GroupChatService.class));
        ReflectionTestUtils.setField(controller, "classGroupMembershipService", classGroups);
        ReflectionTestUtils.setField(controller, "mentorAccess", new MentorAccess(groups, classGroups));
        Person student = MentorRulesTest.student(1);
        when(people.findByUid(student.getUid())).thenReturn(student);
        when(groups.findByName(anyString())).thenReturn(Optional.empty()); // only "CSA" itself is stored
        when(groups.findByName("CSA")).thenReturn(Optional.of(new Groups()));
        when(groups.findGroupMembersWithRolesRaw(anyLong())).thenReturn(List.of());
        when(groups.save(any(Groups.class))).thenAnswer(call -> {
            Groups saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 5L);
            return saved;
        });
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(student.getUid(), null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static GroupsApiController.GroupCreateDto named(String name) {
        GroupsApiController.GroupCreateDto dto = new GroupsApiController.GroupCreateDto();
        ReflectionTestUtils.setField(dto, "name", name);
        return dto;
    }

    @ParameterizedTest
    @ValueSource(strings = {"CSA", "csa", "CSA ", " Csp"})
    void aClassGroupsNameIsTaken(String name) {
        assertEquals(409, controller.createGroup(named(name)).getStatusCode().value());
        verify(groups, never()).save(any());
    }

    @Test
    void bulkCreateSkipsAClassGroupsNameAndMakesTheRest() {
        GroupsApiController.BulkGroupCreateDto bulk = new GroupsApiController.BulkGroupCreateDto();
        ReflectionTestUtils.setField(bulk, "groups", List.of(named("csa"), named("Team Rocket")));
        java.util.Map<?, ?> body = (java.util.Map<?, ?>) controller.bulkCreateGroups(bulk).getBody();
        assertEquals(1, ((List<?>) body.get("created")).size());
        assertEquals(1, ((List<?>) body.get("errors")).size());
    }

    @Test
    void otherNamesStillWork() {
        assertEquals(201, controller.createGroup(named("CSA Team Rocket")).getStatusCode().value());
    }
}
