package io.fieldservice.api.auth.contract;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public final class AuthFailure extends RuntimeException {
    @ModuleApi
    public enum Kind {
        INVALID_INPUT("Email and password are required"),
        INVALID_CREDENTIALS("Invalid email or password"),
        AUTHENTICATION_REQUIRED("Authentication required"),
        ACCESS_DENIED("This account cannot access this resource");

        private final String message;

        Kind(String message) {
            this.message = message;
        }
    }

    private final Kind kind;

    public AuthFailure(Kind kind) {
        super(kind.message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
