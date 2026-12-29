package com.open.spring.scraper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.scraper.security.UrlSafetyValidator;

/** Links on a scraped page must resolve the way a browser resolves them. */
class ScraperRelativeLinksTest {

    private final GenericScraperService service = new GenericScraperService(new UrlSafetyValidator());

    private String resolve(String page, String link) {
        return ReflectionTestUtils.invokeMethod(service, "toAbsoluteUrl", page, link);
    }

    @Test
    void aProtocolRelativeLinkKeepsItsOwnHost() {
        assertEquals("https://cdn.example.org/a", resolve("https://example.com/list", "//cdn.example.org/a"));
    }

    @Test
    void aLinkOnAPageWithoutAPathIsNotGluedToTheHost() {
        assertEquals("https://example.com/page2.html", resolve("https://example.com", "page2.html"));
    }

    @Test
    void anOddLinkDoesNotThrow() {
        assertEquals("https://example.com/files/my%20notes.pdf",
                resolve("https://example.com/files/index.html", "my notes.pdf"));
        assertEquals("a|b", resolve("https://example.com/", "a|b"));
    }

    @Test
    void ordinaryLinksResolveAsBefore() {
        assertEquals("https://example.com/x", resolve("https://example.com/list/a", "/x"));
        assertEquals("https://example.com/list?page=2", resolve("https://example.com/list", "?page=2"));
        assertEquals("https://example.com/list/b", resolve("https://example.com/list/a", "b"));
        assertEquals("https://other.example/x", resolve("https://example.com/list", "https://other.example/x"));
    }
}
