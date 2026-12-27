package com.open.spring.mvc.directmessages;

/**
 * Every limit and timing direct messages use, in one place. Change a number here
 * and the entity, services, and tests that use it follow.
 */
public final class DirectMessageLimits {

    /** Longest message body, in characters. It is also the body column's length, so raising it needs a database change. */
    public static final int MAX_BODY_LENGTH = 2000;

    /** Shortest and longest search query, after trimming. */
    static final int MIN_SEARCH_LENGTH = 2;
    static final int MAX_SEARCH_LENGTH = 100;
    /** The most messages one search returns. */
    static final int MAX_SEARCH_RESULTS = 50;
    /** How many database matches one search reads before checking their plain text. */
    static final int SEARCH_CANDIDATE_LIMIT = 200;
    /** How many characters of context an excerpt keeps on each side of the match. */
    static final int EXCERPT_RADIUS = 60;

    /** Typing signals: at most one per person per conversation in this window. */
    static final long TYPING_THROTTLE_MILLIS = 2000;
    /** Once more typing entries than this are remembered, the stale ones are dropped. */
    static final int TYPING_PRUNE_THRESHOLD = 1000;
    /** How old a typing entry must be to count as stale. */
    static final long TYPING_ENTRY_MAX_AGE_MILLIS = 60_000;

    /** How much of a refused socket destination is written to the log. */
    static final int LOGGED_DESTINATION_LENGTH = 200;

    private DirectMessageLimits() {
    }
}
