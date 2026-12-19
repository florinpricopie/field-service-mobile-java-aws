package io.fieldservice.api.shared;

public final class StorageFailure extends RuntimeException {
    public StorageFailure(RuntimeException cause) {
        super("Storage operation failed", cause);
    }
}
