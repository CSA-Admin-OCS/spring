package com.open.spring.mvc.S3uploads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.open.spring.mvc.chat.ChatService;
import com.open.spring.mvc.groups.GroupChatService;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * What storing and reading files logs: nothing at the server's WARN level when it works or when a
 * file isn't there, one line for a real failure, and never a uid, a file name or a message's text.
 */
class S3FileHandlerLoggingTest {

    private static final String UID = "jane-doe";
    private static final String FILE = "janes-essay.pdf";

    private final Logger logger = (Logger) LoggerFactory.getLogger("com.open.spring.mvc");
    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();
    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();
    private PrintStream out;
    private PrintStream err;
    private Level levelBefore;
    private boolean additiveBefore;
    private S3Client s3;
    private S3FileHandler handler;

    @BeforeEach
    void setUp() {
        s3 = mock(S3Client.class);
        handler = new S3FileHandler();
        ReflectionTestUtils.setField(handler, "s3Client", s3);
        ReflectionTestUtils.setField(handler, "bucketName", "pages-assignments");

        levelBefore = logger.getLevel();
        additiveBefore = logger.isAdditive();
        logger.setLevel(Level.DEBUG);
        logger.setAdditive(false); // so what the console gets below is only what bypasses the logger
        logged.start();
        logger.addAppender(logged);
        out = System.out;
        err = System.err;
        PrintStream capture = new PrintStream(printed, true, StandardCharsets.UTF_8);
        System.setOut(capture);
        System.setErr(capture);
    }

    @AfterEach
    void tearDown() {
        System.setOut(out);
        System.setErr(err);
        logger.detachAppender(logged);
        logger.setLevel(levelBefore);
        logger.setAdditive(additiveBefore);
    }

    private void s3Holds(String text) {
        doReturn(ResponseBytes.fromByteArray(
                GetObjectResponse.builder().build(), text.getBytes(StandardCharsets.UTF_8)))
                .when(s3).getObjectAsBytes(any(GetObjectRequest.class));
    }

    private List<ILoggingEvent> warnings() {
        assertEquals("", printed.toString(StandardCharsets.UTF_8), "nothing bypasses the logger");
        for (ILoggingEvent event : logged.list) {
            assertFalse(event.getFormattedMessage().contains(UID), event.getFormattedMessage());
            assertFalse(event.getFormattedMessage().contains(FILE), event.getFormattedMessage());
        }
        return logged.list.stream().filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN)).toList();
    }

    @Test
    void anUploadAndADownloadThatWorkAreQuiet() {
        s3Holds("hello");

        assertEquals(FILE, handler.uploadFile("aGVsbG8=", FILE, UID));
        assertEquals("aGVsbG8=", handler.decodeFile(UID, FILE));

        assertTrue(warnings().isEmpty());
        assertEquals(List.of("S3 upload stored 5 bytes", "S3 download read 5 bytes"),
                logged.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
    }

    @Test
    void aFileThatIsNotThereIsNotAnError() {
        doThrow(NoSuchKeyException.builder().statusCode(404).message("The specified key does not exist.").build())
                .when(s3).getObjectAsBytes(any(GetObjectRequest.class));

        assertNull(handler.decodeFile(UID, FILE));

        assertTrue(warnings().isEmpty());
    }

    @Test
    void aRefusedReadIsOneLineThatSaysWhy() {
        doThrow(S3Exception.builder().statusCode(403).requestId("REQ-1")
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("AccessDenied").build()).build())
                .when(s3).getObjectAsBytes(any(GetObjectRequest.class));

        assertNull(handler.decodeFile(UID, FILE));

        List<ILoggingEvent> warnings = warnings();
        assertEquals(1, warnings.size());
        assertEquals("S3 download failed: status=403 code=AccessDenied requestId=REQ-1",
                warnings.get(0).getFormattedMessage());
        assertNull(warnings.get(0).getThrowableProxy());
    }

    @Test
    void aMissingBucketIsStillAWarningThoughItIsAlsoA404() {
        doThrow(S3Exception.builder().statusCode(404)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("NoSuchBucket").build()).build())
                .when(s3).getObjectAsBytes(any(GetObjectRequest.class));

        assertNull(handler.decodeFile(UID, FILE));

        assertEquals(1, warnings().size());
    }

    @Test
    void s3OutOfReachIsOneLine() {
        doThrow(SdkClientException.create("Read timed out")).when(s3).getObjectAsBytes(any(GetObjectRequest.class));

        assertNull(handler.decodeFile(UID, FILE));

        assertEquals(List.of("S3 download failed: Read timed out"),
                warnings().stream().map(ILoggingEvent::getFormattedMessage).toList());
    }

    @Test
    void anUnexpectedErrorKeepsItsStackTrace() {
        assertNull(handler.uploadFile("not base64!", FILE, UID));

        List<ILoggingEvent> warnings = warnings();
        assertEquals(1, warnings.size());
        assertNotNull(warnings.get(0).getThrowableProxy());
    }

    @Test
    void aChatLineThatCannotBeReadIsReportedWithoutItsText() {
        s3Holds("{\"message\": \"a private secret\", broken");

        new GroupChatService(handler, new ObjectMapper()).getMessages("Team");
        new ChatService(handler, new ObjectMapper()).getChatHistory(7L);

        List<ILoggingEvent> warnings = warnings();
        assertEquals(2, warnings.size());
        for (ILoggingEvent warning : warnings) {
            assertFalse(warning.getFormattedMessage().contains("secret"), warning.getFormattedMessage());
            assertNull(warning.getThrowableProxy());
        }
    }
}
