package com.open.spring.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;

import jakarta.servlet.Filter;

/** The real MVC chain's form login shares /authenticate's cap on wrong passwords. */
class FormLoginFailureLimitTest {

    private static final String IP = "10.0.0.1";
    private static final String RIGHT = "right";

    private AnnotationConfigWebApplicationContext context;
    private Filter chain;
    private JwtApiController api;

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import(MvcSecurityConfig.class)
    static class Config {
        @Bean JwtAuthenticationEntryPoint entryPoint() {
            return new JwtAuthenticationEntryPoint();
        }

        @Bean LoginFailureLimiter limiter() {
            return new LoginFailureLimiter(10, 15);
        }

        @Bean JwtTokenUtil jwtTokenUtil() {
            JwtTokenUtil util = mock(JwtTokenUtil.class);
            when(util.generateToken(any(), any())).thenReturn("token");
            return util;
        }

        @Bean CookieFactory cookieFactory() {
            CookieFactory factory = mock(CookieFactory.class);
            when(factory.jwtCookie(any())).thenReturn(ResponseCookie.from("jwt_java_spring", "token").build());
            return factory;
        }

        @Bean PersonJpaRepository people() {
            return mock(PersonJpaRepository.class);
        }

        @Bean PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }

        @Bean UserDetailsService users(PasswordEncoder encoder) {
            String hash = encoder.encode(RIGHT);
            return uid -> {
                if (!uid.equals("toby") && !uid.equals("hop")) {
                    throw new UsernameNotFoundException(uid);
                }
                return new User(uid, hash, List.of());
            };
        }
    }

    @BeforeEach
    void start() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Config.class);
        context.refresh();
        chain = context.getBean("springSecurityFilterChain", Filter.class);

        AuthenticationManager rejectsAll = mock(AuthenticationManager.class);
        when(rejectsAll.authenticate(any())).thenThrow(new BadCredentialsException("wrong"));
        api = new JwtApiController();
        ReflectionTestUtils.setField(api, "authenticationManager", rejectsAll);
        ReflectionTestUtils.setField(api, "loginFailureLimiter", context.getBean(LoginFailureLimiter.class));
    }

    @AfterEach
    void stop() {
        context.close();
    }

    private MockHttpServletResponse form(String uid, String password, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setServletPath("/login");
        request.setRemoteAddr(ip);
        request.setParameter("username", uid);
        request.setParameter("password", password);
        MockHttpServletResponse response = new MockHttpServletResponse();
        chain.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private int authenticate(String uid) throws Exception {
        Person person = new Person();
        person.setUid(uid);
        person.setPassword("wrong");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/authenticate");
        request.setRemoteAddr(IP);
        return api.createAuthenticationToken(person, request).getStatusCode().value();
    }

    private void failForm(int times) throws Exception {
        for (int i = 0; i < times; i++) {
            assertEquals("/login?error", form("toby", "wrong", IP).getRedirectedUrl());
        }
    }

    @Test
    void tenFormFailuresBlockEvenTheRightPasswordOnBothLogins() throws Exception {
        failForm(10);
        MockHttpServletResponse blocked = form("toby", RIGHT, IP);
        assertEquals(429, blocked.getStatus());
        assertEquals("900", blocked.getHeader("Retry-After"));
        assertNull(blocked.getHeader("Set-Cookie"));
        assertEquals(429, authenticate("toby"));
    }

    @Test
    void authenticateFailuresBlockTheForm() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertEquals(401, authenticate("toby"));
        }
        assertEquals(429, form("toby", RIGHT, IP).getStatus());
    }

    @Test
    void spacesAndCaseDoNotGiveANewCount() throws Exception {
        failForm(10);
        assertEquals(429, form(" toby ", RIGHT, IP).getStatus());
        assertEquals(429, form("TOBY", RIGHT, IP).getStatus());
        assertEquals(429, authenticate("toby "));
    }

    @Test
    void anotherIpOrAccountStillLogsIn() throws Exception {
        failForm(10);
        assertEquals("/mvc/person/read", form("toby", RIGHT, "10.0.0.2").getRedirectedUrl());
        assertEquals("/mvc/person/read", form("hop", RIGHT, IP).getRedirectedUrl());
    }

    @Test
    void successLogsInAndClearsTheCount() throws Exception {
        failForm(9);
        MockHttpServletResponse success = form("toby", RIGHT, IP);
        assertEquals("/mvc/person/read", success.getRedirectedUrl());
        assertNotNull(success.getHeader("Set-Cookie"));
        failForm(9);
        assertEquals("/mvc/person/read", form("toby", RIGHT, IP).getRedirectedUrl());
    }

    @Test
    void aMissingUsernameIsAnOrdinaryFailure() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setServletPath("/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        chain.doFilter(request, response, new MockFilterChain());
        assertEquals("/login?error", response.getRedirectedUrl());
    }
}
