package com.open.spring.mvc.directmessages;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.PageRequest;

import com.open.spring.mvc.person.Person;

/**
 * Search over the caller's own direct messages. The repository narrows candidates by
 * stored HTML; this service validates the query, checks plain text, and builds excerpts.
 */
final class DirectMessageSearchService {

    private final DirectMessageJpaRepository messageRepository;
    private final DirectMessageProperties properties;

    DirectMessageSearchService(DirectMessageJpaRepository messageRepository, DirectMessageProperties properties) {
        this.messageRepository = messageRepository;
        this.properties = properties;
    }

    List<DirectMessageService.SearchHit> search(Person person, String query, Long conversationId) {
        String term = query == null ? "" : query.trim();
        if (term.length() < DirectMessageLimits.MIN_SEARCH_LENGTH) {
            throw new IllegalArgumentException(
                    "query needs at least " + DirectMessageLimits.MIN_SEARCH_LENGTH + " characters");
        }
        if (term.length() > DirectMessageLimits.MAX_SEARCH_LENGTH) {
            throw new IllegalArgumentException("query is too long");
        }

        String pattern = DirectMessageSearchText.likePattern(term);
        PageRequest page = PageRequest.of(0, properties.getSearchCandidateLimit());
        List<DirectMessage> candidates = conversationId == null
                ? messageRepository.findSearchCandidates(person, pattern, page)
                : messageRepository.findSearchCandidatesInConversation(person, conversationId, pattern, page);

        List<DirectMessageService.SearchHit> hits = new ArrayList<>();
        for (DirectMessage message : candidates) {
            String excerpt = DirectMessageSearchText.excerpt(
                    DirectMessageSearchText.plainText(message.getBody()), term);
            if (excerpt.isEmpty()) {
                continue; // matched only inside the HTML markup
            }
            hits.add(new DirectMessageService.SearchHit(
                    message.getId(),
                    message.getConversation().getId(),
                    message.getSender().getUid(),
                    message.getSender().getName(),
                    message.getSentAt().toString(),
                    excerpt));
            if (hits.size() == DirectMessageLimits.MAX_SEARCH_RESULTS) {
                break;
            }
        }
        return hits;
    }
}
