package io.fieldservice.api.auth.adapter.out.jwt;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class JwtTokensTest {
    private static final String TEST_KEY = "auth-adapter-test-key";
    private static final String ACCOUNT_ID = "100000000000000000000001";

    private final JwtTokens tokens = new JwtTokens(TEST_KEY);

    @Test
    void issuedTokenUsesTheConfiguredKeyAndExpiresAfterOneHour() {
        var issued = tokens.issue(ACCOUNT_ID);
        var claims = JWT.require(Algorithm.HMAC256(TEST_KEY)).build().verify(issued.value());

        assertEquals("HS256", claims.getAlgorithm());
        assertEquals(ACCOUNT_ID, claims.getSubject());
        assertEquals(3_600, issued.expiresIn());
        assertEquals(Duration.ofHours(1), Duration.between(claims.getIssuedAtAsInstant(), claims.getExpiresAtAsInstant()));
        assertEquals(Optional.of(ACCOUNT_ID), tokens.verifiedSubject(issued.value()));
    }

    @Test
    void rejectsExpiredTokensWrongSignaturesAndMissingRequiredClaims() {
        var algorithm = Algorithm.HMAC256(TEST_KEY);
        var now = Instant.now();
        var validExpiry = now.plusSeconds(3_600);
        var expired = JWT.create().withSubject(ACCOUNT_ID).withExpiresAt(now.minusSeconds(60)).sign(algorithm);
        var wrongSignature = JWT.create().withSubject(ACCOUNT_ID).withExpiresAt(validExpiry)
                .sign(Algorithm.HMAC256("wrong-test-key"));
        var noExpiry = JWT.create().withSubject(ACCOUNT_ID).sign(algorithm);
        var noSubject = JWT.create().withExpiresAt(validExpiry).sign(algorithm);

        for (String token : List.of(expired, wrongSignature, noExpiry, noSubject, "invalid jwt")) {
            assertTrue(tokens.verifiedSubject(token).isEmpty());
        }
    }
}
