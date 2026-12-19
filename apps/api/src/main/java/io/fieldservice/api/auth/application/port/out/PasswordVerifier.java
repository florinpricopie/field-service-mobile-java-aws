package io.fieldservice.api.auth.application.port.out;

public interface PasswordVerifier {
    boolean matches(String password, String storedHash);

    void verifyAgainstDummyHash(String password);
}
