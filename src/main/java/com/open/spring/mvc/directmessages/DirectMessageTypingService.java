package com.open.spring.mvc.directmessages;

import java.time.Clock;

import com.open.spring.mvc.person.Person;

/**
 * Typing signals for direct messages: TypingThrottle decides which go out, and this sends
 * them to the conversation's status topic.
 */
final class DirectMessageTypingService {

    private final DirectMessageEvents events;
    private final TypingThrottle throttle;

    DirectMessageTypingService(DirectMessageEvents events, DirectMessageProperties properties) {
        this.events = events;
        this.throttle = new TypingThrottle(properties.getTypingThrottle());
    }

    void setClock(Clock clock) {
        throttle.setClock(clock);
    }

    /** Tells the conversation {@code person} is typing; true when this signal was broadcast. */
    boolean typing(DirectMessageConversation conversation, Person person) {
        if (!throttle.start(conversation.getId(), person.getId())) {
            return false;
        }
        events.sendStatus(conversation.getId(), DirectMessageStatusEvent.typing(
                conversation.getId(), person.getUid(), person.getName()));
        return true;
    }

    /** Sends a stopped-typing frame only when a start signal was sent before it. */
    boolean stoppedTyping(DirectMessageConversation conversation, Person person) {
        if (!throttle.stop(conversation.getId(), person.getId())) {
            return false;
        }
        events.sendStatus(conversation.getId(), DirectMessageStatusEvent.stoppedTyping(
                conversation.getId(), person.getUid(), person.getName()));
        return true;
    }

    /** Forgets a person's last start without sending a frame (the message itself ends typing). */
    void forget(DirectMessageConversation conversation, Person person) {
        throttle.stop(conversation.getId(), person.getId());
    }

    int trackedEntries() {
        return throttle.trackedEntries();
    }
}
