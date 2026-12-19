package io.fieldservice.api.auth.application.port.out;

import java.util.Optional;

@FunctionalInterface
public interface TokenVerifier {
    Optional<String> verifiedSubject(String token);
}
