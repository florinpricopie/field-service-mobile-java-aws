package io.fieldservice.api.auth.application.signin;

import io.fieldservice.api.auth.application.port.in.SignInUseCase;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository;
import io.fieldservice.api.auth.application.port.out.PasswordVerifier;
import io.fieldservice.api.auth.application.port.out.TokenIssuer;
import io.fieldservice.api.auth.contract.AuthFailure;
import io.fieldservice.api.auth.contract.dto.Session;
import io.fieldservice.api.auth.contract.request.SignInRequest;
import io.fieldservice.api.auth.domain.Account;
import io.fieldservice.api.shared.RequestText;

import java.util.Locale;

import static io.fieldservice.api.auth.contract.AuthFailure.Kind.INVALID_CREDENTIALS;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.INVALID_INPUT;

public final class SignInCommand implements SignInUseCase {
    private final AccountReadRepository credentials;
    private final PasswordVerifier passwords;
    private final TokenIssuer tokens;

    public SignInCommand(AccountReadRepository credentials, PasswordVerifier passwords, TokenIssuer tokens) {
        this.credentials = credentials;
        this.passwords = passwords;
        this.tokens = tokens;
    }

    @Override
    public Session execute(SignInRequest request) {
        if (request == null || !validLength(request.email(), 254) || !validLength(request.password(), 256)) {
            throw new AuthFailure(INVALID_INPUT);
        }
        String password = request.password();
        String normalizedEmail = RequestText.trim(request.email()).toLowerCase(Locale.ROOT);
        var stored = credentials.findByEmail(normalizedEmail).orElse(null);
        if (stored == null) {
            passwords.verifyAgainstDummyHash(password);
            throw new AuthFailure(INVALID_CREDENTIALS);
        }
        if (!passwords.matches(password, stored.passwordHash())) {
            throw new AuthFailure(INVALID_CREDENTIALS);
        }

        Account account = stored.account();
        return SessionMapper.toSession(account, tokens.issue(account.id()));
    }

    private static boolean validLength(String value, int maximum) {
        return value != null && !value.isEmpty() && value.codePointCount(0, value.length()) <= maximum;
    }
}
