package io.fieldservice.api.auth.adapter.out.scrypt;

import org.bouncycastle.crypto.generators.SCrypt;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ScryptPasswordsTest {
    private final ScryptPasswords passwords = new ScryptPasswords();

    @Test
    void verifiesTheStoredSaltAndHashFormatWithTheExistingScryptParameters() {
        String password = " test café ";
        byte[] salt = HexFormat.of().parseHex("000102030405060708090a0b0c0d0e0f");
        byte[] hash = SCrypt.generate(password.getBytes(StandardCharsets.UTF_8), salt, 16_384, 8, 1, 64);
        var hex = HexFormat.of();
        String stored = hex.formatHex(salt) + ":" + hex.formatHex(hash);

        assertTrue(passwords.matches(password, stored));
        assertFalse(passwords.matches(password.strip(), stored));
    }

    @Test
    void rejectsMissingAndMalformedStoredHashes() {
        assertFalse(passwords.matches("test password", null));
        assertFalse(passwords.matches("test password", "00".repeat(16) + ":" + "zz".repeat(64)));
    }
}
