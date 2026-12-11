package io.fieldservice.api.workordersreports.r2;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;

import java.net.URI;

final class R2Configuration {
    static final Region REGION = Region.of("auto");

    private R2Configuration() {}

    static String bucket() {
        return requireSetting("R2_BUCKET");
    }

    static StaticCredentialsProvider credentials() {
        return StaticCredentialsProvider.create(AwsBasicCredentials.create(
                requireSetting("R2_ACCESS_KEY_ID"), requireSetting("R2_SECRET_ACCESS_KEY")));
    }

    static URI serviceEndpoint() {
        return endpoint(requireSetting("R2_ENDPOINT"));
    }

    static URI presignEndpoint() {
        String value = System.getenv("R2_PRESIGN_ENDPOINT");
        return value == null || value.isBlank() ? serviceEndpoint() : endpoint(value);
    }

    private static String requireSetting(String name) {
        String value = System.getenv(name);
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
}
