package com.open.spring.mvc.backups;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;

/** Importing one backup file calls a protected endpoint, so it must carry the admin's sign-in. */
class SpecificImportSignInTest {

    @Test
    void theImportCallCarriesTheAdminsCookie(@TempDir Path folder) throws Exception {
        Path directory = Files.createDirectories(folder.resolve("tinkle"));
        Files.writeString(directory.resolve("tinkle_backup_2026-03-02_08-00-00.json"), "[]");
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        server.expect(requestTo("http://localhost:8585/api/tinkle/bulk/create"))
                .andExpect(header(HttpHeaders.COOKIE, "jwt_java_spring=token"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        ImportsController controller = new ImportsController();
        ReflectionTestUtils.setField(controller, "backupBasePath", folder.toString());
        ReflectionTestUtils.setField(controller, "serverPort", "8585");
        ReflectionTestUtils.setField(controller, "restTemplate", restTemplate);

        MockMvcBuilders.standaloneSetup(controller).build()
                .perform(post("/api/imports/specific/import-specific")
                        .param("directoryName", "tinkle")
                        .param("filename", "tinkle_backup_2026-03-02_08-00-00.json")
                        .header(HttpHeaders.COOKIE, "jwt_java_spring=token"))
                .andExpect(status().isOk());

        server.verify();
    }
}
