package com.open.spring.mvc.bathroom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.open.spring.mvc.person.Person;

/** Importing the entries that /api/tinkle/bulk/extract exports must add them to an existing student. */
class TinkleImportTest {

    private static final String MONDAY = "2026-03-02 08:00:00--2026-03-02 08:05:00";
    private static final String TUESDAY = "2026-03-03 09:00:00--2026-03-03 09:10:00";

    private static Tinkle tinkle(String timeIn) {
        Person person = new Person();
        person.setName("Ada Lovelace");
        person.setSid("1234567");
        return new Tinkle(person, timeIn);
    }

    @Test
    void exportedEntriesAreAddedToAnExistingStudent() {
        Tinkle existing = tinkle("");
        existing.setTimeInOutPairs(List.of()); // what the converter gives for an empty column

        existing.addTimeIn(MONDAY + "," + TUESDAY);

        assertEquals(MONDAY + "," + TUESDAY, existing.getTimeIn());
        assertEquals(2, existing.getTimeInOutPairs().size());
    }

    @Test
    void importingTheSameFileTwiceAddsNothing() {
        Tinkle existing = tinkle(MONDAY);

        existing.addTimeIn(MONDAY + "," + TUESDAY);
        existing.addTimeIn(MONDAY + "," + TUESDAY);

        assertEquals(MONDAY + "," + TUESDAY, existing.getTimeIn());
    }

    @Test
    void theScannersTimeOnlyEntriesStillWork() {
        Tinkle existing = tinkle(MONDAY);

        existing.addTimeIn("10:00:00-10:04:00");

        assertEquals(2, existing.getTimeInOutPairs().size());
        assertTrue(existing.getTimeIn().endsWith("10:04:00"));
    }
}
