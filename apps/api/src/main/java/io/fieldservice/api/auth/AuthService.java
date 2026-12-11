package io.fieldservice.api.auth;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.mongodb.client.MongoCollection;
import io.fieldservice.api.ApiFailure;
import io.fieldservice.api.RequestText;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.bouncycastle.crypto.generators.SCrypt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Projections.include;
import static java.util.Objects.requireNonNullElse;

public final class AuthService {
    private static final String TECHNICIAN = "technician";
    private static final int EXPIRES_IN_SECONDS = 3_600;
    private static final int SALT_LENGTH = 16;
    private static final int HASH_LENGTH = 64;
    private static final String DUMMY_HASH = "00".repeat(SALT_LENGTH) + ":" + "00".repeat(HASH_LENGTH);

    private final MongoCollection<Document> users;
    private final Algorithm signingAlgorithm;
    private final JWTVerifier verifier;

    public AuthService(MongoCollection<Document> users, String jwtSecret) {
        this.users = users;
        signingAlgorithm = Algorithm.HMAC256(jwtSecret);
        verifier = JWT.require(signingAlgorithm).withClaimPresence("sub").withClaimPresence("exp").build();
    }

    public Optional<Session> signIn(String email, String password) {
        String normalizedEmail = RequestText.trim(email).toLowerCase(Locale.ROOT);
        Document account = users.find(eq("email", normalizedEmail)).first();
        String passwordHash = account == null ? DUMMY_HASH : account.getString("passwordHash");
        if (!verifyPassword(password, passwordHash) || account == null) {
            return Optional.empty();
        }

        User user = User.fromDocument(account);
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String accessToken = JWT.create()
                .withSubject(user.id())
                .withIssuedAt(issuedAt)
                .withExpiresAt(issuedAt.plusSeconds(EXPIRES_IN_SECONDS))
                .sign(signingAlgorithm);
        Technician technician = TECHNICIAN.equals(user.role()) ? new Technician(user.id(), user.displayName()) : null;
        return Optional.of(new Session(accessToken, EXPIRES_IN_SECONDS, user, technician));
    }

    public User requireRole(String authorization, String role) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw authenticationRequired();
        }

        String subject;
        try {
            var token = verifier.verify(authorization.substring(7));
            subject = token.getSubject();
            if (token.getExpiresAtAsInstant() == null || subject == null || !ObjectId.isValid(subject)) {
                throw authenticationRequired();
            }
        } catch (JWTVerificationException failure) {
            throw authenticationRequired();
        }

        Document account = users.find(eq("_id", new ObjectId(subject)))
                .projection(include("displayName", "role", "companyId")).first();
        if (account == null) {
            throw authenticationRequired();
        }
        User user = User.fromDocument(account);
        if (!role.equals(user.role()) || ("manager".equals(role) && user.companyId() == null)) {
            throw new ApiFailure(403, "This account cannot access this resource");
        }
        return user;
    }

    private static ApiFailure authenticationRequired() {
        return new ApiFailure(401, "Authentication required");
    }

    private static boolean verifyPassword(String password, String storedHash) {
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

    public record User(String id, String displayName, String role, String companyId) {
        private static User fromDocument(Document account) {
            ObjectId companyId = account.getObjectId("companyId");
            return new User(account.getObjectId("_id").toHexString(), account.getString("displayName"),
                    requireNonNullElse(account.getString("role"), TECHNICIAN),
                    companyId == null ? null : companyId.toHexString());
        }
    }

    public record Technician(String id, String displayName) {}

    public record Session(String accessToken, int expiresIn, User user,
                          @JsonInclude(JsonInclude.Include.NON_NULL) Technician technician) {}
}
