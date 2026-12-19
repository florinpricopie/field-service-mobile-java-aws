package io.fieldservice.api.shared;

/** Storage failed. A write that threw this exception may have committed. */
public final class PersistenceFailure extends RuntimeException {
    public PersistenceFailure(RuntimeException cause) {
        super("Database operation failed", cause);
    }
}
