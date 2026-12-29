package com.open.spring.mvc.directmessages;

/**
 * The direct message numbers that are part of how the code, the database or the page works, so
 * changing one is a code change. The numbers a server may tune are in DirectMessageProperties.
 */
public final class DirectMessageLimits {

    /** Longest message body, in characters. It is also the body column's length, so raising it needs a database change. */
    public static final int MAX_BODY_LENGTH = 2000;

    /** Shortest and longest search query, after trimming. Pages has its own copy of the shortest. */
    static final int MIN_SEARCH_LENGTH = 2;
    static final int MAX_SEARCH_LENGTH = 100;
    /** The most messages one search returns. Pages has its own copy, to say there may be more. */
    static final int MAX_SEARCH_RESULTS = 50;
    /** How many characters of context an excerpt keeps on each side of the match. */
    static final int EXCERPT_RADIUS = 60;

    /** Once more typing entries than this are remembered, the stale ones are dropped. */
    static final int TYPING_PRUNE_THRESHOLD = 1000;
    /** How old a typing entry must be to count as stale. */
    static final long TYPING_ENTRY_MAX_AGE_MILLIS = 60_000;

    /** How much of a refused socket destination is written to the log. */
    static final int LOGGED_DESTINATION_LENGTH = 200;

    private DirectMessageLimits() {
    }
}
