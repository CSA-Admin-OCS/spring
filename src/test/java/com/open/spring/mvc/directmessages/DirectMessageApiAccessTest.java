package com.open.spring.mvc.directmessages;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.LongStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.directmessages.DirectMessageService.ReadMarker;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.person.PersonJpaRepository;
import com.open.spring.mvc.push.PushNotificationService;
import com.open.spring.mvc.reactions.MessageReactionService;

/**
 * Who may use the typing, read and read-state routes (401 signed out, 403 not in the
 * conversation, 404 no such conversation), and the search route's limits. The controller
 * and services are real; only the repositories and the socket are mocked.
 */
class DirectMessageApiAccessTest {

    private static final Long CONVERSATION_ID = 7L;
    private static final Long MISSING_ID = 99L;
    private static final String STATUS_TOPIC = "/topic/dm/7/status";

    private DirectMessageJpaRepository messages;
    private DirectMessageReadStateJpaRepository readStates;
    private SimpMessagingTemplate socket;
    private DirectMessageApiController controller;
    private Person alice;
    private Person bob;
    private DirectMessageConversation conversation;

    private static Person person(Long id, String uid) {
        Person person = new Person();
        ReflectionTestUtils.setField(person, "id", id);
        person.setUid(uid);
        person.setName(uid);
        person.setRoles(new ArrayList<>(List.of("ROLE_STUDENT")));
        return person;
    }

    private static UserDetails signedIn(String uid) {
        return User.withUsername(uid).password("unused").build();
    }

    private DirectMessage message(long id, String body) {
        DirectMessage message = new DirectMessage(conversation, bob, body);
        ReflectionTestUtils.setField(message, "id", id);
        return message;
    }

    @BeforeEach
    void setUp() {
        messages = mock(DirectMessageJpaRepository.class);
        readStates = mock(DirectMessageReadStateJpaRepository.class);
        socket = mock(SimpMessagingTemplate.class);
        DirectMessageConversationJpaRepository conversations = mock(DirectMessageConversationJpaRepository.class);
        PersonJpaRepository people = mock(PersonJpaRepository.class);
        MessageReactionService reactions = mock(MessageReactionService.class);
        DirectMessageConversationService conversationService = new DirectMessageConversationService(conversations);
        controller = new DirectMessageApiController(
                new DirectMessageService(conversationService, messages, readStates, socket,
                        mock(PushNotificationService.class), reactions, new DirectMessageProperties()),
                conversationService, people, reactions);

        alice = person(1L, "alice");
        bob = person(2L, "bob");
        Person carol = person(3L, "carol");
        when(people.findByUid("alice")).thenReturn(alice);
        when(people.findByUid("carol")).thenReturn(carol);
        conversation = new DirectMessageConversation(new ArrayList<>(List.of(alice, bob)));
        ReflectionTestUtils.setField(conversation, "id", CONVERSATION_ID);
        when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(conversation));
        when(conversations.findById(MISSING_ID)).thenReturn(Optional.empty());
    }

    /** Asserts a route's answer when signed out, to an outsider, and for a missing conversation. */
    private void assertParticipantsOnly(Route route) {
        assertEquals(HttpStatus.UNAUTHORIZED, route.call(null, CONVERSATION_ID).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, route.call(signedIn("carol"), CONVERSATION_ID).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, route.call(signedIn("alice"), MISSING_ID).getStatusCode());
        verifyNoInteractions(messages, readStates, socket);
    }

    private interface Route {
        ResponseEntity<Object> call(UserDetails user, Long conversationId);
    }

    @Test
    void onlyAParticipantMaySignalTyping() {
        assertParticipantsOnly(controller::typing);

        assertEquals(HttpStatus.NO_CONTENT, controller.typing(signedIn("alice"), CONVERSATION_ID).getStatusCode());
        verify(socket).convertAndSend(eq(STATUS_TOPIC), any(Object.class));
    }

    @Test
    void onlyAParticipantMaySignalTheyStoppedTyping() {
        assertParticipantsOnly(controller::stoppedTyping);

        // Nothing was being typed, so the participant's 204 sends no frame either.
        assertEquals(HttpStatus.NO_CONTENT,
                controller.stoppedTyping(signedIn("alice"), CONVERSATION_ID).getStatusCode());
        verifyNoInteractions(socket);
    }

    @Test
    void onlyAParticipantMayMarkTheConversationRead() {
        assertParticipantsOnly(controller::markRead);

        DirectMessage latest = message(42L, "hello");
        when(messages.findTopByConversationOrderByIdDesc(conversation)).thenReturn(Optional.of(latest));
        when(readStates.findByConversationAndPerson(conversation, alice)).thenReturn(Optional.empty());

        assertEquals(HttpStatus.NO_CONTENT, controller.markRead(signedIn("alice"), CONVERSATION_ID).getStatusCode());
        verify(readStates).save(any());
        verify(socket).convertAndSend(eq(STATUS_TOPIC), any(Object.class));
    }

    @Test
    void onlyAParticipantMaySeeWhoHasRead() {
        assertParticipantsOnly(controller::getReadState);

        when(readStates.findByConversation(conversation)).thenReturn(List.of());

        ResponseEntity<Object> response = controller.getReadState(signedIn("alice"), CONVERSATION_ID);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(new ReadMarker("bob", "bob", null, null)), response.getBody());
    }

    private void assertSearchRefused(String query, String expectedError) {
        ResponseEntity<Object> response = controller.searchMessages(signedIn("alice"), query, null);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(Map.of("error", expectedError), response.getBody());
    }

    @Test
    void searchNeedsASignedInCaller() {
        assertEquals(HttpStatus.UNAUTHORIZED, controller.searchMessages(null, "hello", null).getStatusCode());
        verifyNoInteractions(messages);
    }

    @Test
    void aSearchThatIsMissingTooShortOrTooLongIs400WithAReason() {
        String tooShort = "query needs at least " + DirectMessageLimits.MIN_SEARCH_LENGTH + " characters";
        assertSearchRefused(null, tooShort);
        assertSearchRefused("   ", tooShort);
        assertSearchRefused("x".repeat(DirectMessageLimits.MIN_SEARCH_LENGTH - 1), tooShort);
        assertSearchRefused("x".repeat(DirectMessageLimits.MAX_SEARCH_LENGTH + 1), "query is too long");
        verifyNoInteractions(messages);
    }

    @Test
    void theShortestAndLongestAllowedSearchesWork() {
        when(messages.findSearchCandidates(any(), anyString(), any())).thenReturn(List.of());

        for (int length : new int[] {DirectMessageLimits.MIN_SEARCH_LENGTH, DirectMessageLimits.MAX_SEARCH_LENGTH}) {
            ResponseEntity<Object> response = controller.searchMessages(signedIn("alice"), "x".repeat(length), null);
            assertEquals(HttpStatus.OK, response.getStatusCode());
        }
    }

    @Test
    void searchReturnsAtMostTheResultLimit() {
        List<DirectMessage> matches = LongStream.rangeClosed(1, DirectMessageLimits.MAX_SEARCH_RESULTS + 1)
                .mapToObj(id -> message(id, "hello " + id))
                .toList();
        when(messages.findSearchCandidates(any(), anyString(), any())).thenReturn(matches);

        ResponseEntity<Object> response = controller.searchMessages(signedIn("alice"), "hello", null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(DirectMessageLimits.MAX_SEARCH_RESULTS, ((List<?>) response.getBody()).size());
    }
}
