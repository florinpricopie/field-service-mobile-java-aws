package io.fieldservice.api.workordersreports.r2;

import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.services.s3.S3Client;

import java.time.Duration;

public final class R2PhotoStorage {
    private final String bucket;
    private final S3Client client;

    private R2PhotoStorage() {
        bucket = R2Configuration.bucket();
        client = S3Client.builder()
                .endpointOverride(R2Configuration.serviceEndpoint())
                .region(R2Configuration.REGION)
                .credentialsProvider(R2Configuration.credentials())
                .forcePathStyle(true)
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(2)))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(5)))
                .build();
    }

    public static R2PhotoStorage fromEnvironment() {
        return new R2PhotoStorage();
    }

    public void put(String key, byte[] jpeg) {
        client.putObject(request -> request.bucket(bucket).key(key)
                .contentType("image/jpeg").cacheControl("private, no-store"), RequestBody.fromBytes(jpeg));
    }

    public void delete(String key) {
        client.deleteObject(request -> request.bucket(bucket).key(key));
    }
}
