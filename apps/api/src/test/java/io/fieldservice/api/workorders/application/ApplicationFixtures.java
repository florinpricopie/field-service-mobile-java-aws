package io.fieldservice.api.workorders.application;

import io.fieldservice.api.workorders.application.port.out.PhotoLinkSigner;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class ApplicationFixtures {
    private ApplicationFixtures() {}

    public record Read(WorkOrderStatus status, PhotoLinkSigner signer) {}

    public record FileSignature(List<Path> paths) {}

    public static final class FileAccess {
        boolean exists(String file) {
            return Files.exists(Path.of(file));
        }
    }
}
