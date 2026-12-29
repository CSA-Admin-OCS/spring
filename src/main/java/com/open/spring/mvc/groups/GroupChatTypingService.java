package com.open.spring.mvc.groups;

import java.time.Clock;

import org.springframework.stereotype.Service;

import com.open.spring.mvc.directmessages.DirectMessageProperties;
import com.open.spring.mvc.directmessages.TypingThrottle;
import com.open.spring.mvc.person.Person;

/**
 * "Who is typing" for a group chat, sent over REST so the name comes from the signed-in account rather than
 * from whatever a socket client claims (open group-chat-architecture.md for the known issue about typingStart).
 * The frames are the typingStartServer and typingStopServer ones the socket path already sends, on
 * /topic/group/{id}, so every page that follows the group hears them the same way.
 *
 * Nothing is stored. A person's start signals are let through at most once per group in dm.typing-throttle, the
 * same setting and TypingThrottle direct messages use; a stop goes out only after a start that went out, so a stop
 * with nothing before it tells nobody anything.
 */
@Service
public class GroupChatTypingService {

    private final GroupChatRealtimeService realtimeService;
    private final TypingThrottle throttle;

    public GroupChatTypingService(GroupChatRealtimeService realtimeService, DirectMessageProperties properties) {
        this.realtimeService = realtimeService;
        this.throttle = new TypingThrottle(properties.getTypingThrottle());
    }

    void setClock(Clock clock) {
        throttle.setClock(clock);
    }

    /** Tells the group {@code person} is typing. Returns whether the signal was broadcast. */
    public boolean started(Long groupId, Person person) {
        if (!throttle.start(groupId, person.getId())) {
            return false;
        }
        realtimeService.publishTyping(groupId, person.getName(), true);
        return true;
    }

    /**
     * Tells the group {@code person} stopped typing (cleared the box, sent, or went idle). Forgets their last
     * start, so typing again shows at once. Returns whether the signal was broadcast.
     */
    public boolean stopped(Long groupId, Person person) {
        if (!throttle.stop(groupId, person.getId())) {
            return false;
        }
        realtimeService.publishTyping(groupId, person.getName(), false);
        return true;
    }
}
