package com.open.spring.mvc.S3uploads;

import java.net.URI;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.github.cdimascio.dotenv.Dotenv;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

// TODO: Change the BUCKET NAME from pages-assignments to something else

@Service
@Slf4j
// @ConditionalOnProperty(name = "file.storage-type", havingValue = "prod")
public class S3FileHandler implements FileHandler {

    /** The most keys S3 takes in one DeleteObjects call. */
    private static final int MAX_KEYS_PER_CALL = 1000;

    @Value("${aws.s3.bucket-name}")
    private String bucketName;

    @Value("${aws.s3.access-key-id}")
    private String accessKey;

    @Value("${aws.s3.secret-access-key}")
    private String secretKey;

    @Value("${aws.s3.region}")
    private String region;

    private S3Client s3Client;

    @PostConstruct
    public void init() {
        if (isBlank(accessKey) || isBlank(secretKey) || isBlank(region) || isBlank(bucketName)) {
            log.warn("S3 is disabled: missing AWS credentials/region/bucket. Upload API will return errors until configured.");
            return;
        }

        AwsBasicCredentials credentials = AwsBasicCredentials.create(accessKey.trim(), secretKey.trim());

        var builder = S3Client.builder()
                .region(Region.of(region.trim()))
                .credentialsProvider(StaticCredentialsProvider.create(credentials));

        String endpoint = Dotenv.configure().ignoreIfMissing().load().get("AWS_S3_ENDPOINT");

        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
            builder.serviceConfiguration(
                    software.amazon.awssdk.services.s3.S3Configuration.builder()
                            .pathStyleAccessEnabled(true)
                            .build()
            );
        }

        this.s3Client = builder.build();
    }

    /** Whether this server has S3 settings (AWS credentials, region and bucket). Without them nothing is stored. */
    public boolean isConfigured() {
        return s3Client != null;
    }

    @Override
    public String uploadFile(String base64Data, String filename, String uid) {
        if (s3Client == null) {
            log.warn("S3 upload attempted but S3 client is not configured.");
            return null;
        }
        String key = generateKey(uid, filename);

        try {
            byte[] fileData = Base64.getDecoder().decode(base64Data);

            PutObjectRequest putOb = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build();

            s3Client.putObject(putOb, RequestBody.fromBytes(fileData));
            log.debug("S3 upload stored {} bytes", fileData.length);

            return filename;
        } catch (Exception e) {
            logFailure("upload", e);
            return null;
        }
    }

    /**
     * Like uploadFile, but a write that fails throws instead of answering null, so a caller can
     * tell S3 being unavailable for a moment (a throttle, a 5xx, no connection) from a request
     * S3 refused.
     */
    public String uploadFileOrThrow(String base64Data, String filename, String uid) {
        if (s3Client == null) {
            throw new IllegalStateException("S3 client is not configured");
        }
        s3Client.putObject(PutObjectRequest.builder()
                        .bucket(bucketName)
                        .key(generateKey(uid, filename))
                        .build(),
                RequestBody.fromBytes(Base64.getDecoder().decode(base64Data)));
        return filename;
    }

    @Override
    public String decodeFile(String uid, String filename) {
        if (s3Client == null) {
            log.debug("S3 download attempted but S3 client is not configured.");
            return null;
        }
        String key = generateKey(uid, filename);

        try {
            GetObjectRequest getOb = GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build();

            ResponseBytes<GetObjectResponse> objectBytes = s3Client.getObjectAsBytes(getOb);
            byte[] data = objectBytes.asByteArray();
            log.debug("S3 download read {} bytes", data.length);

            return Base64.getEncoder().encodeToString(data);
        } catch (Exception e) {
            logFailure("download", e);
            return null;
        }
    }

    @Override
    public boolean deleteFiles(String uid) {
        if (s3Client == null) {
            log.warn("S3 delete attempted but S3 client is not configured.");
            return false;
        }
        String prefix = uid + "/";

        try {
            // 1. List objects to delete
            List<ObjectIdentifier> objectsToDelete = listKeys(prefix).stream()
                    .map(key -> ObjectIdentifier.builder().key(key).build())
                    .collect(Collectors.toList());

            // 2. Batch delete, at most MAX_KEYS_PER_CALL at a time
            for (int start = 0; start < objectsToDelete.size(); start += MAX_KEYS_PER_CALL) {
                int end = Math.min(start + MAX_KEYS_PER_CALL, objectsToDelete.size());
                DeleteObjectsRequest deleteReq = DeleteObjectsRequest.builder()
                        .bucket(bucketName)
                        .delete(Delete.builder().objects(objectsToDelete.subList(start, end)).build())
                        .build();

                s3Client.deleteObjects(deleteReq);
            }
            log.debug("S3 delete removed {} files", objectsToDelete.size());
            return true;
        } catch (Exception e) {
            logFailure("delete", e);
            return false;
        }
    }

    @Override
    public List<String> listFiles(String prefix) {
        if (s3Client == null) {
            log.debug("S3 list attempted but S3 client is not configured.");
            return new ArrayList<>();
        }

        try {
            return listKeys(prefix);
        } catch (Exception e) {
            logFailure("list", e);
            return new ArrayList<>();
        }
    }

    @Override
    public Map<String, Long> listFileSizes(String prefix) {
        Map<String, Long> sizes = new LinkedHashMap<>();
        if (s3Client == null) {
            log.debug("S3 list attempted but S3 client is not configured.");
            return sizes;
        }

        try {
            String continuationToken = null;
            do {
                ListObjectsV2Request.Builder request = ListObjectsV2Request.builder()
                        .bucket(bucketName)
                        .prefix(prefix);
                if (continuationToken != null) {
                    request.continuationToken(continuationToken);
                }
                ListObjectsV2Response page = s3Client.listObjectsV2(request.build());
                page.contents().forEach(object -> sizes.put(object.key(), object.size()));
                continuationToken = Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
            } while (continuationToken != null);
            return sizes;
        } catch (Exception e) {
            logFailure("list", e);
            return new LinkedHashMap<>();
        }
    }

    @Override
    public boolean fileExists(String uid, String filename) {
        if (s3Client == null) {
            log.debug("S3 fileExists check attempted but S3 client is not configured.");
            return false;
        }
        String key = generateKey(uid, filename);
        try {
            s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Like fileExists, but only "not found" (404) reads as false: any other failure to check
     * (a throttle, a 5xx, no connection) throws. For a caller that must never write over a
     * file, a check that failed is not a free path.
     */
    public boolean fileExistsOrThrow(String uid, String filename) {
        if (s3Client == null) {
            throw new IllegalStateException("S3 client is not configured");
        }
        try {
            s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucketName)
                    .key(generateKey(uid, filename))
                    .build());
            return true;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    /**
     * Like decodeFile, but only "not found" (404) reads as nothing stored: any other failure to
     * read (a throttle, a 5xx, no connection) throws. For a caller that writes back what it read,
     * a read that failed is not an empty file. With no S3 client there is nothing to read and
     * nothing can be written, so that reads as nothing stored, as in decodeFile.
     */
    public String decodeFileOrThrow(String uid, String filename) {
        if (s3Client == null) {
            log.debug("S3 download attempted but S3 client is not configured.");
            return null;
        }
        try {
            ResponseBytes<GetObjectResponse> objectBytes = s3Client.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(generateKey(uid, filename))
                    .build());
            return Base64.getEncoder().encodeToString(objectBytes.asByteArray());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return null;
            }
            throw e;
        }
    }

    /**
     * Logs a failure this class answers with null, false or an empty list. A file that isn't there
     * is normal (a new group has no messages file), so it is debug only; a missing bucket, also a
     * 404, is not. When S3 refused or couldn't be reached, one line says what happened; AWS can look the request up by its id. Anything else
     * is a bug or bad data, so it keeps its stack trace. The key is never logged: it holds a
     * person's uid and the name they gave the file.
     */
    private static void logFailure(String operation, Exception e) {
        if (e instanceof NoSuchKeyException) {
            log.debug("S3 {} found nothing stored", operation);
        } else if (e instanceof S3Exception answered) {
            AwsErrorDetails details = answered.awsErrorDetails();
            log.warn("S3 {} failed: status={} code={} requestId={}", operation, answered.statusCode(),
                    details == null ? "unknown" : details.errorCode(), answered.requestId());
        } else if (e instanceof SdkClientException) {
            log.warn("S3 {} failed: {}", operation, e.getMessage());
        } else {
            log.warn("S3 {} failed", operation, e);
        }
    }

    /** Every key under the prefix. S3 answers at most 1000 at a time, so this follows the pages. */
    private List<String> listKeys(String prefix) {
        List<String> keys = new ArrayList<>();
        String continuationToken = null;
        do {
            ListObjectsV2Response page = s3Client.listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(bucketName)
                    .prefix(prefix)
                    .continuationToken(continuationToken)
                    .build());
            page.contents().forEach(s3Object -> keys.add(s3Object.key()));
            continuationToken = Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
        } while (continuationToken != null);
        return keys;
    }

    private String generateKey(String uid, String filename) {
        return uid + "/" + filename;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
