package io.fieldservice.api.auth.adapter.out.scrypt;

import io.fieldservice.api.auth.application.port.out.PasswordVerifier;
import org.bouncycastle.crypto.generators.SCrypt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

public final class ScryptPasswords implements PasswordVerifier {
    private static final int SALT_LENGTH = 16;
    private static final int HASH_LENGTH = 64;
    private static final String DUMMY_HASH = "00".repeat(SALT_LENGTH) + ":" + "00".repeat(HASH_LENGTH);

    @Override
    public void verifyAgainstDummyHash(String password) {
        matches(password, DUMMY_HASH);
    }

    @Override
    public boolean matches(String password, String storedHash) {
        if (storedHash == null) {
            return false;
        }
        int separator = SALT_LENGTH * 2;
        if (storedHash.length() != separator + 1 + HASH_LENGTH * 2 || storedHash.charAt(separator) != ':') {
            return false;
        }

        byte[] salt;
        byte[] expected;
        try {
            salt = HexFormat.of().parseHex(storedHash, 0, separator);
            expected = HexFormat.of().parseHex(storedHash, separator + 1, storedHash.length());
        } catch (IllegalArgumentException invalidHash) {
            return false;
        }

        // Match the Node.js scrypt defaults used by the original MongoDB accounts.
        byte[] actual = SCrypt.generate(password.getBytes(StandardCharsets.UTF_8), salt, 16_384, 8, 1, HASH_LENGTH);
        return MessageDigest.isEqual(expected, actual);
    }
}
