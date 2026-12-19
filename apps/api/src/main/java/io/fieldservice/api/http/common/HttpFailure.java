package io.fieldservice.api.http.common;

public final class HttpFailure extends RuntimeException {
    public enum Kind {
        INVALID_INPUT(400), NOT_FOUND(404), PHOTO_TOO_LARGE(413), UNSUPPORTED_REPORT_FORMAT(415);

        private final int status;

        Kind(int status) {
            this.status = status;
        }

        int status() {
            return status;
        }
    }

    private final Kind kind;

    public HttpFailure(Kind kind, String message) {
        this(kind, message, null);
    }

    public HttpFailure(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
