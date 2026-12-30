package com.open.spring.mvc.S3uploads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;

/** S3 lists at most 1000 files per call; listing and deleting a bigger folder must cover all of it. */
class S3FileHandlerPagingTest {

    private static final int FILES = 1200;

    private final S3Client s3 = mock(S3Client.class);
    private final S3FileHandler handler = new S3FileHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "s3Client", s3);
        ReflectionTestUtils.setField(handler, "bucketName", "pages-assignments");
        when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(call -> {
            boolean first = call.getArgument(0, ListObjectsV2Request.class).continuationToken() == null;
            List<S3Object> page = IntStream.range(first ? 0 : 1000, first ? 1000 : FILES)
                    .mapToObj(i -> S3Object.builder().key("CSA/file-" + i).build()).toList();
            return ListObjectsV2Response.builder().contents(page).isTruncated(first)
                    .nextContinuationToken(first ? "page-2" : null).build();
        });
    }

    @Test
    void everyFileIsListed() {
        assertEquals(FILES, handler.listFiles("CSA/").size());
    }

    @Test
    void everyFileIsDeletedInCallsS3Accepts() {
        assertTrue(handler.deleteFiles("CSA"));

        ArgumentCaptor<DeleteObjectsRequest> calls = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(s3, atLeastOnce()).deleteObjects(calls.capture());
        List<Integer> sizes = calls.getAllValues().stream().map(call -> call.delete().objects().size()).toList();
        assertEquals(List.of(1000, 200), sizes);
    }
}
