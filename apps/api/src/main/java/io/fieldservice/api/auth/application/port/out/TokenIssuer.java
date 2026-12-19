package io.fieldservice.api.auth.application.port.out;

@FunctionalInterface
public interface TokenIssuer {
    IssuedToken issue(String accountId);

    record IssuedToken(String value, int expiresIn) {}
}
