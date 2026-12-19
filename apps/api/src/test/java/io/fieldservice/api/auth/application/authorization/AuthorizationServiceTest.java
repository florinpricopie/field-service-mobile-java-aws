package io.fieldservice.api.auth.application.authorization;

import io.fieldservice.api.auth.application.port.out.AccountReadRepository;
import io.fieldservice.api.auth.contract.AuthFailure;
import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.auth.domain.Account;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static io.fieldservice.api.auth.contract.AuthFailure.Kind.ACCESS_DENIED;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.AUTHENTICATION_REQUIRED;
import static io.fieldservice.api.auth.domain.AccountRole.Known.MANAGER;
import static io.fieldservice.api.auth.domain.AccountRole.Known.TECHNICIAN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class AuthorizationServiceTest {
    private static final String ACCOUNT_ID = "100000000000000000000001";
    private static final String COMPANY_ID = "300000000000000000000001";
    private static final String TOKEN = "verified-token";

    private final TestAccounts accounts = new TestAccounts();
    private final AuthorizationService access = new AuthorizationService(accounts,
            token -> TOKEN.equals(token) ? Optional.of(ACCOUNT_ID) : Optional.empty());

    @Test
    void theSameTokenUsesCurrentCompanyMembershipAndAccountExistence() {
        accounts.current = new Account(ACCOUNT_ID, "Test Account", MANAGER, COMPANY_ID);
        assertEquals(new ManagerIdentity(ACCOUNT_ID, COMPANY_ID), access.requireManager(TOKEN));

        String newCompanyId = "300000000000000000000002";
        accounts.current = new Account(ACCOUNT_ID, "Test Account", MANAGER, newCompanyId);
        assertEquals(new ManagerIdentity(ACCOUNT_ID, newCompanyId), access.requireManager(TOKEN));

        accounts.current = new Account(ACCOUNT_ID, "Test Account", MANAGER, null);
        var noCompany = assertThrows(AuthFailure.class, () -> access.requireManager(TOKEN));
        assertEquals(ACCESS_DENIED, noCompany.kind());

        accounts.current = null;
        var noAccount = assertThrows(AuthFailure.class, () -> access.requireManager(TOKEN));
        assertEquals(AUTHENTICATION_REQUIRED, noAccount.kind());
    }

    @Test
    void aTechnicianHasTechnicianAccessWithoutCompanyMembership() {
        accounts.current = new Account(ACCOUNT_ID, "Test Account", TECHNICIAN, null);
        assertEquals(new TechnicianIdentity(ACCOUNT_ID), access.requireTechnician(TOKEN));

        var wrongRole = assertThrows(AuthFailure.class, () -> access.requireManager(TOKEN));
        assertEquals(ACCESS_DENIED, wrongRole.kind());

        accounts.current = new Account(ACCOUNT_ID, "Test Account", MANAGER, COMPANY_ID);
        var changedRole = assertThrows(AuthFailure.class, () -> access.requireTechnician(TOKEN));
        assertEquals(ACCESS_DENIED, changedRole.kind());
    }

    @Test
    void missingAndRejectedTokensCannotTriggerAnAccountLookup() {
        var authorization = new AuthorizationService(accounts, token -> {
            assertEquals("invalid-token", token);
            return Optional.empty();
        });

        var missing = assertThrows(AuthFailure.class, () -> authorization.requireTechnician(null));
        var invalid = assertThrows(AuthFailure.class, () -> authorization.requireTechnician("invalid-token"));
        assertEquals(AUTHENTICATION_REQUIRED, missing.kind());
        assertEquals(missing.kind(), invalid.kind());
        assertEquals("Authentication required", missing.getMessage());
        assertEquals(missing.getMessage(), invalid.getMessage());
        assertEquals(0, accounts.lookups);
    }

    private static final class TestAccounts implements AccountReadRepository {
        private Account current;
        private int lookups;

        @Override
        public Optional<Credentials> findByEmail(String email) {
            throw new AssertionError("Authorization should use the current account lookup");
        }

        @Override
        public Optional<Account> findById(String id) {
            lookups++;
            return Optional.ofNullable(current).filter(account -> account.id().equals(id));
        }
    }
}
