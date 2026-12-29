package com.open.spring.mvc.comment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;

/** Deleting a comment deletes its whole thread and nothing else. */
class CommentThreadDeleteTest {

    private final Map<Long, Comment> stored = new TreeMap<>();

    private void store(long id, Long parentId) {
        Comment comment = new Comment("issue-1", "text " + id, "alice");
        comment.setId(id);
        comment.setParentCommentId(parentId);
        stored.put(id, comment);
    }

    @Test
    void repliesToRepliesAreDeletedToo() {
        CommentJPA comments = mock(CommentJPA.class);
        when(comments.findById(anyLong())).thenAnswer(call -> Optional.ofNullable(stored.get(call.<Long>getArgument(0))));
        when(comments.findByParentCommentId(anyLong())).thenAnswer(call -> stored.values().stream()
                .filter(comment -> call.getArgument(0).equals(comment.getParentCommentId())).toList());
        doAnswer(call -> stored.remove(call.<Comment>getArgument(0).getId())).when(comments).delete(any());
        doAnswer(call -> {
            call.<Iterable<Comment>>getArgument(0).forEach(comment -> stored.remove(comment.getId()));
            return null;
        }).when(comments).deleteAll(any());
        store(1, null);
        store(2, 1L);
        store(3, 2L);
        store(4, 3L);
        store(5, null);
        store(6, 5L);

        var response = new CommentApiController(comments).deleteComment(1L,
                User.withUsername("alice").password("ignored").authorities("ROLE_USER").build());

        assertEquals(200, response.getStatusCode().value());
        assertEquals(Set.of(5L, 6L), stored.keySet());
    }
}
