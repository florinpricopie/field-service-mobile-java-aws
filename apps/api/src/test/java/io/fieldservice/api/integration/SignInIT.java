package io.fieldservice.api.integration;

import io.fieldservice.api.auth.adapter.out.jwt.JwtTokens;
import io.fieldservice.api.auth.adapter.out.mongo.MongoAccountReadRepository;
import io.fieldservice.api.auth.adapter.out.scrypt.ScryptPasswords;
import io.fieldservice.api.auth.application.authorization.AuthorizationService;
import io.fieldservice.api.auth.application.signin.SignInCommand;
import io.fieldservice.api.auth.contract.AuthFailure;
import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.Session;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.auth.contract.request.SignInRequest;
import io.fieldservice.api.auth.domain.Account;
import io.fieldservice.api.auth.domain.AccountRole;
import org.bouncycastle.crypto.generators.SCrypt;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Updates.set;
import static com.mongodb.client.model.Updates.unset;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.ACCESS_DENIED;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.AUTHENTICATION_REQUIRED;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.INVALID_CREDENTIALS;
import static io.fieldservice.api.auth.domain.AccountRole.Known.MANAGER;
import static io.fieldservice.api.auth.domain.AccountRole.Known.TECHNICIAN;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SignInIT extends MongoFixture {
    private static final String PASSWORD = " fixture café ";
    private final JwtTokens tokens = new JwtTokens("integration-signing-key");

    @Test
    void signsInWithStoredScryptCredentialsAndAuthorizesAgainstTheCurrentAccount() {
        var company = new ObjectId();
        var movedCompany = new ObjectId();
        var manager = new ObjectId();
        var legacy = new ObjectId();
        String hash = passwordHash();
        var legacyAccount = account(legacy, "Alex", null, null).append("email", "alex@example.test").append("passwordHash", hash);
        legacyAccount.remove("role");
        users.insertMany(List.of(account(manager, "Mara", company, "manager")
                .append("email", "mara@example.test").append("passwordHash", hash), legacyAccount));

        var accounts = new MongoAccountReadRepository(users);
        var login = new SignInCommand(accounts, new ScryptPasswords(), tokens);
        var access = new AuthorizationService(accounts, tokens);
        var managerSession = login.execute(new SignInRequest(" MARA@EXAMPLE.TEST ", PASSWORD));
        var legacySession = login.execute(new SignInRequest("alex@example.test", PASSWORD));
        assertEquals(3_600, managerSession.expiresIn());
        assertEquals(new Session.AccountView(manager.toHexString(), "Mara", "manager", company.toHexString()),
                managerSession.account());
        assertNull(managerSession.technician());
        assertEquals(new Session.AccountView(legacy.toHexString(), "Alex", "technician", null), legacySession.account());
        assertEquals(new Session.TechnicianView(legacy.toHexString(), "Alex"), legacySession.technician());

        String managerToken = managerSession.accessToken();
        String technicianToken = legacySession.accessToken();
        assertEquals(new ManagerIdentity(manager.toHexString(), company.toHexString()), access.requireManager(managerToken));
        assertEquals(new TechnicianIdentity(legacy.toHexString()), access.requireTechnician(technicianToken));
        assertEquals(ACCESS_DENIED, assertThrows(AuthFailure.class, () -> access.requireTechnician(managerToken)).kind());
        assertEquals(ACCESS_DENIED, assertThrows(AuthFailure.class, () -> access.requireManager(technicianToken)).kind());

        String forged = new JwtTokens("different-signing-key").issue(manager.toHexString()).value();
        assertEquals(AUTHENTICATION_REQUIRED, assertThrows(AuthFailure.class, () -> access.requireManager(forged)).kind());
        users.updateOne(eq("_id", manager), set("companyId", movedCompany));
        assertEquals(new ManagerIdentity(manager.toHexString(), movedCompany.toHexString()), access.requireManager(managerToken));
        users.updateOne(eq("_id", manager), unset("companyId"));
        assertEquals(ACCESS_DENIED, assertThrows(AuthFailure.class, () -> access.requireManager(managerToken)).kind());
        users.deleteOne(eq("_id", legacy));
        assertEquals(AUTHENTICATION_REQUIRED,
                assertThrows(AuthFailure.class, () -> access.requireTechnician(technicianToken)).kind());
    }

    @Test
    void loginPreservesUnrecognizedRoleTextWithoutGrantingEitherRole() {
        var id = new ObjectId();
        var company = new ObjectId();
        String email = "other@example.test";
        String storedRole = "Manager";
        users.insertOne(account(id, "Other", company, storedRole).append("email", email).append("passwordHash", passwordHash()));

        var accounts = new MongoAccountReadRepository(users);
        var login = new SignInCommand(accounts, new ScryptPasswords(), tokens);
        var access = new AuthorizationService(accounts, tokens);
        var session = login.execute(new SignInRequest(email, PASSWORD));

        assertEquals(new AccountRole.Unrecognized(storedRole), accounts.findById(id.toHexString()).orElseThrow().role());
        assertEquals(storedRole, session.account().role());
        assertNull(session.technician());
        assertEquals(ACCESS_DENIED, assertThrows(AuthFailure.class, () -> access.requireManager(session.accessToken())).kind());
        assertEquals(ACCESS_DENIED, assertThrows(AuthFailure.class, () -> access.requireTechnician(session.accessToken())).kind());
    }

    @Test
    void missingAccountAndIncorrectPasswordReturnTheSameFailure() {
        users.insertOne(account(new ObjectId(), "Alex", null, "technician")
                .append("email", "alex@example.test").append("passwordHash", passwordHash()));
        var login = new SignInCommand(new MongoAccountReadRepository(users), new ScryptPasswords(), tokens);

        var wrong = assertThrows(AuthFailure.class,
                () -> login.execute(new SignInRequest("alex@example.test", PASSWORD.strip())));
        var missing = assertThrows(AuthFailure.class,
                () -> login.execute(new SignInRequest("missing@example.test", PASSWORD)));
        assertEquals(INVALID_CREDENTIALS, wrong.kind());
        assertEquals("Invalid email or password", wrong.getMessage());
        assertEquals(wrong.kind(), missing.kind());
        assertEquals(wrong.getMessage(), missing.getMessage());
    }

    @Test
    void accountLookupsKeepCredentialsAndCurrentLegacyIdentity() {
        var accounts = new MongoAccountReadRepository(users);
        var manager = new ObjectId();
        var company = new ObjectId();
        var legacy = new ObjectId();
        users.insertMany(List.of(account(manager, "Manager", company, "manager")
                        .append("email", "manager@example.test").append("passwordHash", "stored-hash"),
                account(legacy, "Legacy", null, null).append("email", "legacy@example.test")));

        var credentials = accounts.findByEmail("manager@example.test").orElseThrow();
        assertEquals("stored-hash", credentials.passwordHash());
        assertEquals(new Account(manager.toHexString(), "Manager", MANAGER, company.toHexString()), credentials.account());
        assertEquals(Optional.of(credentials.account()), accounts.findById(manager.toHexString().toUpperCase(Locale.ROOT)));
        assertEquals(new Account(legacy.toHexString(), "Legacy", TECHNICIAN, null),
                accounts.findById(legacy.toHexString()).orElseThrow());
        users.updateOne(eq("_id", manager), unset("companyId"));
        assertNull(accounts.findById(manager.toHexString()).orElseThrow().companyId());
        assertTrue(accounts.findById("invalid").isEmpty());
        assertTrue(accounts.findById(new ObjectId().toHexString()).isEmpty());
        assertTrue(accounts.findByEmail("missing@example.test").isEmpty());
    }

    private static String passwordHash() {
        var hex = HexFormat.of();
        byte[] salt = hex.parseHex("000102030405060708090a0b0c0d0e0f");
        byte[] hash = SCrypt.generate(PASSWORD.getBytes(UTF_8), salt, 16_384, 8, 1, 64);
        return hex.formatHex(salt) + ":" + hex.formatHex(hash);
    }
}
