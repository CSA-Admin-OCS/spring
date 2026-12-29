package com.open.spring.mvc.directmessages;

import java.time.Duration;

import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Direct message settings a server may tune by itself, bound from dm.* in application.properties
 * and checked at startup. A number the database, the page or the code depends on is not a
 * setting: it belongs in DirectMessageLimits.
 */
@Component
@ConfigurationProperties(prefix = "dm")
@Validated
@Data
public class DirectMessageProperties {

    /** How many database matches one search reads before checking their plain text. */
    @Min(DirectMessageLimits.MAX_SEARCH_RESULTS)
    private int searchCandidateLimit = 200;

    /**
     * Typing signals: at most one per person per chat in this window. Group chat uses it too. It can't
     * be longer than TypingThrottle remembers a signal.
     */
    @NotNull
    @DurationMin(millis = 0)
    @DurationMax(millis = DirectMessageLimits.TYPING_ENTRY_MAX_AGE_MILLIS)
    private Duration typingThrottle = Duration.ofSeconds(2);
}
