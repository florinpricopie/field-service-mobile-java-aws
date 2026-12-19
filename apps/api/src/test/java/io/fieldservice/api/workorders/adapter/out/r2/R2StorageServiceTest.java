package io.fieldservice.api.workorders.adapter.out.r2;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class R2StorageServiceTest {
    private final Map<String, String> settings = new HashMap<>(Map.of(
            "R2_BUCKET", "test-bucket",
            "R2_ACCESS_KEY_ID", "test-key",
            "R2_SECRET_ACCESS_KEY", "test-secret"));

    @Test
    void signsAPathStylePhotoLinkForFiveMinutesWithoutAnObjectStore() {
        settings.put("R2_PRESIGN_ENDPOINT", "https://photos.example.test");
        var storage = new R2StorageService(settings::get);

        var signed = URI.create(storage.presignRead("proof.jpg"));
        var parameters = Arrays.asList(signed.getRawQuery().split("&"));
        assertEquals("photos.example.test", signed.getHost());
        assertEquals("/test-bucket/proof.jpg", signed.getPath());
        assertTrue(parameters.contains("X-Amz-Expires=300"));
        assertTrue(parameters.stream().anyMatch(parameter -> parameter.matches("X-Amz-Signature=[0-9a-f]{64}")));
    }

    @Test
    void defersConfigurationAndUsesTheStorageEndpointWhenTheSigningEndpointIsBlank() {
        var storage = new R2StorageService(settings::get);
        assertThrows(IllegalStateException.class, () -> storage.presignRead("proof.jpg"));

        settings.put("R2_ENDPOINT", "https://bucket.example.test");
        settings.put("R2_PRESIGN_ENDPOINT", " ");
        assertEquals("bucket.example.test", URI.create(storage.presignRead("proof.jpg")).getHost());
    }
}
