package io.fieldservice.api.auth.adapter.out;

import io.fieldservice.api.auth.application.port.out.TokenVerifier;

import java.util.Optional;

public final class LocalVerifier implements TokenVerifier {
    @Override
    public Optional<String> verifiedSubject(String token) {
        return Optional.empty();
    }
}
