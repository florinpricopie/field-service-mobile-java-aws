package io.fieldservice.api.workorders.adapter.out.r2;

import io.fieldservice.api.shared.StorageFailure;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;
import java.util.function.Function;
import java.util.function.Supplier;

public final class R2StorageService implements PhotoStorage {
    private static final Region REGION = Region.of("auto");
    private static final Duration LINK_LIFETIME = Duration.ofMinutes(5);

    private final Function<String, String> environment;
    private Settings settings;
    private S3Client client;
    private S3Presigner presigner;

    public R2StorageService() {
        this(System::getenv);
    }

    public R2StorageService(Function<String, String> environment) {
        this.environment = environment;
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        var storage = client();
        String bucket = settings().bucket();
        invoke(() -> storage.putObject(request -> request.bucket(bucket).key(key)
                .contentType(contentType).cacheControl("private, no-store"), RequestBody.fromBytes(content)));
    }

    @Override
    public void delete(String key) {
        var storage = client();
        String bucket = settings().bucket();
        invoke(() -> storage.deleteObject(request -> request.bucket(bucket).key(key)));
    }

    @Override
    public String presignRead(String key) {
        var signer = presigner();
        String bucket = settings().bucket();
        return invoke(() -> signer.presignGetObject(request -> request.signatureDuration(LINK_LIFETIME)
                .getObjectRequest(get -> get.bucket(bucket).key(key))).url().toExternalForm());
    }

    private synchronized S3Client client() {
        if (client == null) {
            var endpoint = endpoint(required("R2_ENDPOINT"));
            var credentials = settings().credentials();
            client = invoke(() -> S3Client.builder()
                    .endpointOverride(endpoint)
                    .region(REGION)
                    .credentialsProvider(credentials)
                    .forcePathStyle(true)
                    .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                    .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                    .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(2)))
                    .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(5)))
                    .build());
        }
        return client;
    }

    @SuppressWarnings("deprecation") // Signed reads need only the Host header.
    private synchronized S3Presigner presigner() {
        if (presigner == null) {
            String override = environment.apply("R2_PRESIGN_ENDPOINT");
            var endpoint = endpoint(override == null || override.isBlank() ? required("R2_ENDPOINT") : override);
            var credentials = settings().credentials();
            presigner = invoke(() -> S3Presigner.builder()
                    .endpointOverride(endpoint)
                    .region(REGION)
                    .credentialsProvider(credentials)
                    .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true)
                            .checksumValidationEnabled(false).build())
                    .build());
        }
        return presigner;
    }

    private synchronized Settings settings() {
        if (settings == null) {
            String bucket = required("R2_BUCKET");
            String accessKey = required("R2_ACCESS_KEY_ID");
            String secret = required("R2_SECRET_ACCESS_KEY");
            var credentials = invoke(() -> StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secret)));
            settings = new Settings(bucket, credentials);
        }
        return settings;
    }

    private String required(String name) {
        String value = environment.apply(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required for photo storage");
        }
        return value;
    }

    private static URI endpoint(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getHost() != null && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
                return uri;
            }
        } catch (IllegalArgumentException invalidUri) {
            throw new IllegalStateException("Expected an HTTP(S) photo storage endpoint");
        }
        throw new IllegalStateException("Expected an HTTP(S) photo storage endpoint");
    }

    private static <T> T invoke(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (SdkException failure) {
            throw new StorageFailure(failure);
        }
    }

    private record Settings(String bucket, AwsCredentialsProvider credentials) {}
}
