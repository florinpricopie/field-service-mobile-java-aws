package io.fieldservice.api.auth.application.port.out;

import io.fieldservice.api.auth.domain.Account;

import java.util.Optional;

public interface AccountReadRepository {
    Optional<Credentials> findByEmail(String normalizedEmail);

    Optional<Account> findById(String id);

    record Credentials(Account account, String passwordHash) {}
}
