package io.fieldservice.api.auth.application.signin;

import io.fieldservice.api.auth.application.port.out.TokenIssuer;
import io.fieldservice.api.auth.contract.dto.Session;
import io.fieldservice.api.auth.domain.Account;

final class SessionMapper {
    private SessionMapper() {}

    static Session toSession(Account account, TokenIssuer.IssuedToken token) {
        var view = new Session.AccountView(account.id(), account.displayName(), account.role().value(), account.companyId());
        var technician = account.isTechnician() ? new Session.TechnicianView(account.id(), account.displayName()) : null;
        return new Session(token.value(), token.expiresIn(), view, technician);
    }
}
