package com.open.spring.mvc.directmessages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.data.domain.Pageable;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.push.PushNotificationService;
import com.open.spring.mvc.reactions.MessageReactionService;

/** The dm.* settings: their defaults, that a changed one is used, and that a bad one stops startup. */
class DirectMessagePropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class, ValidationAutoConfiguration.class))
            .withUserConfiguration(DirectMessageProperties.class);

    private final DirectMessageJpaRepository messages = mock(DirectMessageJpaRepository.class);

    private DirectMessageService service(DirectMessageProperties properties) {
        return new DirectMessageService(mock(DirectMessageConversationService.class), messages,
                mock(DirectMessageReadStateJpaRepository.class), mock(SimpMessagingTemplate.class),
                mock(PushNotificationService.class), mock(MessageReactionService.class), properties);
    }

    private static Person person(Long id, String uid) {
        Person person = new Person();
        ReflectionTestUtils.setField(person, "id", id);
        person.setUid(uid);
        person.setName(uid);
        return person;
    }

    @Test
    void applicationPropertiesHoldsTheSameDefaultsAsTheClass() throws IOException {
        Properties file = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        String[] dmSettings = file.stringPropertyNames().stream()
                .filter(name -> name.startsWith("dm."))
                .map(name -> name + "=" + file.getProperty(name))
                .toArray(String[]::new);

        assertEquals(2, dmSettings.length);
        runner.withPropertyValues(dmSettings).run(context -> {
            DirectMessageProperties properties = context.getBean(DirectMessageProperties.class);
            assertEquals(new DirectMessageProperties(), properties);
            assertEquals(200, properties.getSearchCandidateLimit());
            assertEquals(Duration.ofSeconds(2), properties.getTypingThrottle());
        });
    }

    @Test
    void aChangedTypingThrottleIsUsed() {
        runner.withPropertyValues("dm.typing-throttle=5s").run(context -> {
            DirectMessageService service = service(context.getBean(DirectMessageProperties.class));
            Clock clock = mock(Clock.class);
            service.setClock(clock);
            Person alice = person(1L, "alice");
            DirectMessageConversation conversation =
                    new DirectMessageConversation(new ArrayList<>(List.of(alice, person(2L, "bob"))));
            ReflectionTestUtils.setField(conversation, "id", 7L);

            when(clock.millis()).thenReturn(100_000L);
            assertTrue(service.typing(conversation, alice));
            when(clock.millis()).thenReturn(104_999L);
            assertFalse(service.typing(conversation, alice));
            when(clock.millis()).thenReturn(105_000L);
            assertTrue(service.typing(conversation, alice));
        });
    }

    @Test
    void aChangedSearchCandidateLimitIsUsed() {
        runner.withPropertyValues("dm.search-candidate-limit=75").run(context -> {
            when(messages.findSearchCandidates(any(), anyString(), any())).thenReturn(List.of());

            service(context.getBean(DirectMessageProperties.class)).searchMessages(person(1L, "alice"), "hello");

            ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
            verify(messages).findSearchCandidates(any(), anyString(), page.capture());
            assertEquals(75, page.getValue().getPageSize());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "dm.search-candidate-limit=49", "dm.typing-throttle=61s", "dm.typing-throttle=-1s"})
    void aSettingThatCannotWorkStopsStartup(String setting) {
        runner.withPropertyValues(setting).run(context -> assertThat(context).hasFailed());
    }
}
