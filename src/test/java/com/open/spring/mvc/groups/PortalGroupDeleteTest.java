package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.PersonJpaRepository;

/** The portal's Delete follows the same rule as DELETE /api/groups/{id}: an admin, and never a class group. */
class PortalGroupDeleteTest {

    private final GroupsDetailsService groups = mock(GroupsDetailsService.class);
    private final GroupsViewController controller = new GroupsViewController();

    @BeforeEach
    void setUp() {
        CourseGroupProperties courses = mock(CourseGroupProperties.class);
        when(courses.getGroupNames()).thenReturn(List.of("CSA"));
        ReflectionTestUtils.setField(controller, "repository", groups);
        ReflectionTestUtils.setField(controller, "classGroupMembershipService", new ClassGroupMembershipService(
                mock(GroupsJpaRepository.class), mock(PersonJpaRepository.class), courses));
        when(groups.get(9L)).thenReturn(named("CSA"));
        when(groups.get(7L)).thenReturn(named("Team Rocket"));
    }

    private static Groups named(String name) {
        Groups group = new Groups();
        group.setName(name);
        return group;
    }

    private static Authentication admin() {
        User user = new User("fake-admin", "not-used", AuthorityUtils.createAuthorityList("ROLE_ADMIN"));
        return new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    }

    @Test
    void aClassGroupIsNotDeleted() {
        assertEquals("redirect:/error/401", controller.groupDelete(admin(), 9L));
        verify(groups, never()).delete(anyLong());
    }

    @Test
    void anyOtherGroupStillIs() {
        assertEquals("redirect:/mvc/groups/read", controller.groupDelete(admin(), 7L));
        verify(groups).delete(7L);
    }
}
