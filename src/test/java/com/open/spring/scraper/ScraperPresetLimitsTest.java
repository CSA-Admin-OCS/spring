package com.open.spring.scraper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.open.spring.scraper.dto.ScrapeRequest;
import com.open.spring.scraper.presets.ScraperPresetRegistry;
import com.open.spring.scraper.security.UrlSafetyValidator;

/** A preset's own limits apply unless the request sends limits. */
class ScraperPresetLimitsTest {

    private int maxPagesUsed(ScrapeRequest request) {
        GenericScraperService scraper = mock(GenericScraperService.class);
        new ScraperController(scraper, new ScraperPresetRegistry(), mock(UrlSafetyValidator.class)).run(request);
        ArgumentCaptor<ScrapeRequest> merged = ArgumentCaptor.forClass(ScrapeRequest.class);
        verify(scraper).run(merged.capture());
        return merged.getValue().getLimits().getMaxPages();
    }

    private static ScrapeRequest preset() {
        ScrapeRequest request = new ScrapeRequest();
        request.setPreset("dallas-academicworks");
        return request;
    }

    @Test
    void thePresetsLimitsAreUsedWhenTheRequestSendsNone() {
        assertEquals(20, maxPagesUsed(preset())); // limits.maxPages in dallas-academicworks.yaml
    }

    @Test
    void limitsInTheRequestStillWin() {
        ScrapeRequest request = preset();
        ScrapeRequest.LimitsConfig limits = new ScrapeRequest.LimitsConfig();
        limits.setMaxPages(2);
        request.setLimits(limits);

        assertEquals(2, maxPagesUsed(request));
    }
}
