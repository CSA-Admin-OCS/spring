package com.open.spring.scraper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.scraper.security.UrlSafetyValidator;

/** "queryParamPages" pagination must only change the page number of the start URL. */
class ScraperPageQueryTest {

    private final GenericScraperService service = new GenericScraperService(new UrlSafetyValidator());

    private String page(String url, String number) {
        return ReflectionTestUtils.invokeMethod(service, "withQueryParam", url, "page", number);
    }

    @Test
    void encodedCharactersStayEncoded() {
        assertEquals("https://example.com/my%20list?q=R%26D&page=2",
                page("https://example.com/my%20list?q=R%26D", "2"));
    }

    @Test
    void aPageNumberAlreadyInTheUrlIsReplaced() {
        assertEquals("https://example.com/list?q=a&page=2", page("https://example.com/list?page=1&q=a", "2"));
    }

    @Test
    void aUrlWithoutAQueryGetsOne() {
        assertEquals("https://example.com/list?page=1", page("https://example.com/list", "1"));
    }
}
