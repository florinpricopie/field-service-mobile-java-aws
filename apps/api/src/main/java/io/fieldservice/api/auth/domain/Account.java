package io.fieldservice.api.auth.domain;

import java.util.Objects;

import static io.fieldservice.api.auth.domain.AccountRole.Known.MANAGER;
import static io.fieldservice.api.auth.domain.AccountRole.Known.TECHNICIAN;

public record Account(String id, String displayName, AccountRole role, String companyId) {
    public Account {
        Objects.requireNonNull(role);
    }

    public boolean isManager() {
        return role == MANAGER;
    }

    public boolean isTechnician() {
        return role == TECHNICIAN;
    }
}
