package com.open.spring.mvc.backups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;

/** A database import that failed must show the error page, not the success page. */
class ImportFailureReportedTest {

    private final ImportsController controller = new ImportsController();

    @Test
    void anUploadThatIsNotABackupShowsTheErrorPage() {
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.manualImport(new MockMultipartFile("file", "backup.json", "application/json",
                "not json".getBytes(StandardCharsets.UTF_8)), model);

        assertEquals("db_management/db_error", view);
        assertTrue(model.get("message").toString().contains("Failed to import data"));
    }

    @Test
    void aRestoreThatCannotReachTheDatabaseIsAnError(@TempDir Path folder) throws Exception {
        DataSource broken = mock(DataSource.class);
        when(broken.getConnection()).thenThrow(new SQLException("no connection"));
        ReflectionTestUtils.setField(controller, "dataSource", broken);
        File backup = Files.writeString(folder.resolve("backup.json"), "{}").toFile();

        String outcome;
        try {
            outcome = "returned: " + ReflectionTestUtils.invokeMethod(controller, "importFromFile", backup);
        } catch (IllegalStateException e) {
            outcome = "threw";
        }

        assertEquals("threw", outcome);
    }
}
