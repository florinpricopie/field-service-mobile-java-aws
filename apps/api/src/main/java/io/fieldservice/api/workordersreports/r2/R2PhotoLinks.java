package io.fieldservice.api.workordersreports.r2;

import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.time.Duration;

public final class R2PhotoLinks {
    private static final Duration LINK_LIFETIME = Duration.ofMinutes(5);

    private final String bucket;
    private final S3Presigner presigner;

    @SuppressWarnings("deprecation") // The SDK presigner uses this setting for links that need only a Host header.
    private R2PhotoLinks() {
        bucket = R2Configuration.bucket();
        presigner = S3Presigner.builder()
                .endpointOverride(R2Configuration.presignEndpoint())
                .region(R2Configuration.REGION)
                .credentialsProvider(R2Configuration.credentials())
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true)
                        .checksumValidationEnabled(false).build())
                .build();
    }

    public static R2PhotoLinks fromEnvironment() {
        return new R2PhotoLinks();
    }

    public String presignRead(String key) {
        return presigner.presignGetObject(request -> request.signatureDuration(LINK_LIFETIME)
                .getObjectRequest(get -> get.bucket(bucket).key(key))).url().toExternalForm();
    }
}
