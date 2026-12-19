package io.fieldservice.api.auth.application.authorization;

import io.fieldservice.api.auth.application.port.in.AuthorizationUseCase;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository;
import io.fieldservice.api.auth.application.port.out.TokenVerifier;
import io.fieldservice.api.auth.contract.AuthFailure;
import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.auth.domain.Account;

import static io.fieldservice.api.auth.contract.AuthFailure.Kind.ACCESS_DENIED;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.AUTHENTICATION_REQUIRED;

public final class AuthorizationService implements AuthorizationUseCase {
    private final AccountReadRepository accounts;
    private final TokenVerifier tokens;

    public AuthorizationService(AccountReadRepository accounts, TokenVerifier tokens) {
        this.accounts = accounts;
        this.tokens = tokens;
    }

    @Override
    public ManagerIdentity requireManager(String token) {
        Account account = authenticate(token);
        if (!account.isManager() || account.companyId() == null) {
            throw accessDenied();
        }
        return new ManagerIdentity(account.id(), account.companyId());
    }

    @Override
    public TechnicianIdentity requireTechnician(String token) {
        Account account = authenticate(token);
        if (!account.isTechnician()) {
            throw accessDenied();
        }
        return new TechnicianIdentity(account.id());
    }

    private Account authenticate(String token) {
        if (token == null) {
            throw authenticationRequired();
        }
        return tokens.verifiedSubject(token)
                .flatMap(accounts::findById)
                .orElseThrow(AuthorizationService::authenticationRequired);
    }

    private static AuthFailure authenticationRequired() {
        return new AuthFailure(AUTHENTICATION_REQUIRED);
    }

    private static AuthFailure accessDenied() {
        return new AuthFailure(ACCESS_DENIED);
    }
}
