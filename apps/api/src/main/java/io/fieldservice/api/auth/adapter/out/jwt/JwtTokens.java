package io.fieldservice.api.auth.adapter.out.jwt;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import io.fieldservice.api.auth.application.port.out.TokenIssuer;
import io.fieldservice.api.auth.application.port.out.TokenVerifier;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

public final class JwtTokens implements TokenIssuer, TokenVerifier {
    private static final int EXPIRES_IN_SECONDS = 3_600;

    private final Algorithm signingAlgorithm;
    private final JWTVerifier verifier;

    public static JwtTokens fromEnvironment() {
        String secret = System.getenv("JWT_SECRET");
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET is required");
        }
        return new JwtTokens(secret);
    }

    public JwtTokens(String secret) {
        signingAlgorithm = Algorithm.HMAC256(secret);
        verifier = JWT.require(signingAlgorithm).withClaimPresence("sub").withClaimPresence("exp").build();
    }

    @Override
    public IssuedToken issue(String accountId) {
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String value = JWT.create()
                .withSubject(accountId)
                .withIssuedAt(issuedAt)
                .withExpiresAt(issuedAt.plusSeconds(EXPIRES_IN_SECONDS))
                .sign(signingAlgorithm);
        return new IssuedToken(value, EXPIRES_IN_SECONDS);
    }

    @Override
    public Optional<String> verifiedSubject(String token) {
        try {
            var verified = verifier.verify(token);
            return verified.getExpiresAtAsInstant() == null ? Optional.empty() : Optional.ofNullable(verified.getSubject());
        } catch (JWTVerificationException failure) {
            return Optional.empty();
        }
    }
}
