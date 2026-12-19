package io.fieldservice.api.auth.application.signin;

import io.fieldservice.api.auth.application.port.out.AccountReadRepository.Credentials;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository;
import io.fieldservice.api.auth.application.port.out.PasswordVerifier;
import io.fieldservice.api.auth.application.port.out.TokenIssuer.IssuedToken;
import io.fieldservice.api.auth.contract.AuthFailure;
import io.fieldservice.api.auth.contract.dto.Session;
import io.fieldservice.api.auth.contract.request.SignInRequest;
import io.fieldservice.api.auth.domain.Account;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static io.fieldservice.api.auth.contract.AuthFailure.Kind.INVALID_CREDENTIALS;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.INVALID_INPUT;
import static io.fieldservice.api.auth.domain.AccountRole.Known.MANAGER;
import static io.fieldservice.api.auth.domain.AccountRole.Known.TECHNICIAN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SignInCommandTest {
    private static final String EMAIL = "account@example.test";
    private static final String ACCOUNT_ID = "100000000000000000000001";
    private static final String STORED_HASH = "test-hash";

    private final List<String> lookedUpEmails = new ArrayList<>();
    private final List<String> issuedSubjects = new ArrayList<>();
    private final TestPasswords passwords = new TestPasswords();
    private Account account = new Account(ACCOUNT_ID, "Test Technician", TECHNICIAN, null);
    private final AccountReadRepository accounts = new AccountReadRepository() {
        @Override
        public Optional<Credentials> findByEmail(String email) {
            lookedUpEmails.add(email);
            return EMAIL.equals(email) ? Optional.of(new Credentials(account, STORED_HASH)) : Optional.empty();
        }

        @Override
        public Optional<Account> findById(String id) {
            throw new AssertionError("Sign-in should use the credential lookup");
        }
    };
    private final SignInCommand signIn = new SignInCommand(accounts, passwords, accountId -> {
        issuedSubjects.add(accountId);
        return new IssuedToken("test-token", 3_600);
    });

    @Test
    void signInNormalizesEmailAndBuildsATechnicianSession() {
        passwords.accepted = true;
        var session = signIn.execute(new SignInRequest("\ufeff\u2003ACCOUNT@EXAMPLE.TEST\u2002", " padded password "));

        assertEquals(new Session("test-token", 3_600,
                new Session.AccountView(ACCOUNT_ID, "Test Technician", "technician", null),
                new Session.TechnicianView(ACCOUNT_ID, "Test Technician")), session);
        assertEquals(List.of(EMAIL), lookedUpEmails);
        assertEquals(List.of(new PasswordCheck(" padded password ", STORED_HASH)), passwords.storedChecks);
        assertTrue(passwords.dummyChecks.isEmpty());
        assertEquals(List.of(ACCOUNT_ID), issuedSubjects);
    }

    @Test
    void signInReturnsAManagerSessionWithNoCompanyMembership() {
        passwords.accepted = true;
        account = new Account(ACCOUNT_ID, "Manager", MANAGER, null);

        var session = signIn.execute(new SignInRequest(EMAIL, "password"));

        assertEquals(new Session.AccountView(ACCOUNT_ID, "Manager", "manager", null), session.account());
        assertNull(session.technician());
        assertEquals(List.of(ACCOUNT_ID), issuedSubjects);
    }

    @Test
    void wrongPasswordAndMissingAccountReturnTheSameResultAndBothVerifyAPassword() {
        var wrongPassword = assertThrows(AuthFailure.class, () -> signIn.execute(new SignInRequest(EMAIL, "wrong password")));
        var missingAccount = assertThrows(AuthFailure.class,
                () -> signIn.execute(new SignInRequest("missing@example.test", "wrong password")));

        assertEquals(INVALID_CREDENTIALS, wrongPassword.kind());
        assertEquals(wrongPassword.kind(), missingAccount.kind());
        assertEquals("Invalid email or password", wrongPassword.getMessage());
        assertEquals(wrongPassword.getMessage(), missingAccount.getMessage());
        assertEquals(List.of(new PasswordCheck("wrong password", STORED_HASH)), passwords.storedChecks);
        assertEquals(List.of("wrong password"), passwords.dummyChecks);
        assertTrue(issuedSubjects.isEmpty());
    }

    @Test
    void invalidInputStopsBeforeCredentialLookupOrTokenIssuance() {
        var invalid = new SignInRequest[] {null, new SignInRequest(null, "password"),
                new SignInRequest(EMAIL, ""), new SignInRequest("x".repeat(255), "password"),
                new SignInRequest(EMAIL, "🔧".repeat(257))};
        for (var request : invalid) {
            var failure = assertThrows(AuthFailure.class, () -> signIn.execute(request));
            assertEquals(INVALID_INPUT, failure.kind());
            assertEquals("Email and password are required", failure.getMessage());
        }
        assertTrue(lookedUpEmails.isEmpty());
        assertTrue(passwords.storedChecks.isEmpty());
        assertTrue(passwords.dummyChecks.isEmpty());
        assertTrue(issuedSubjects.isEmpty());
    }

    private static final class TestPasswords implements PasswordVerifier {
        private final List<PasswordCheck> storedChecks = new ArrayList<>();
        private final List<String> dummyChecks = new ArrayList<>();
        private boolean accepted;

        @Override
        public boolean matches(String password, String storedHash) {
            storedChecks.add(new PasswordCheck(password, storedHash));
            return accepted;
        }

        @Override
        public void verifyAgainstDummyHash(String password) {
            dummyChecks.add(password);
        }
    }

    private record PasswordCheck(String password, String hash) {}
}
