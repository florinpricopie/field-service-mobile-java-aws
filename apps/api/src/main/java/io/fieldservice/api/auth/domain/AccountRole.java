package io.fieldservice.api.auth.domain;

import java.util.Objects;

public sealed interface AccountRole permits AccountRole.Known, AccountRole.Unrecognized {
    String value();

    enum Known implements AccountRole {
        MANAGER("manager"),
        TECHNICIAN("technician");

        private final String value;

        Known(String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }

    /** Retains the stored value for the login response. */
    record Unrecognized(String value) implements AccountRole {
        public Unrecognized {
            Objects.requireNonNull(value);
        }
    }
}
