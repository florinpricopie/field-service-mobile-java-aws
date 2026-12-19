package io.fieldservice.api.auth;

import io.fieldservice.api.auth.adapter.out.LocalVerifier;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository.Credentials;
import io.fieldservice.api.auth.application.port.out.TokenVerifier;
import io.fieldservice.api.auth.domain.Account;
import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;

import java.util.List;
import java.util.function.Supplier;

public final class AuthBoundaryFixtures {
    private AuthBoundaryFixtures() {}

    public interface WorkOrderSignature {
        WorkOrderSummary summary();
    }

    @ModuleApi
    public static final class LeakingOperation {
        public List<Credentials> execute() {
            return List.of();
        }
    }

    @ModuleApi
    public static final class LeakingTypeBound {
        public <T extends Account> List<T> execute() {
            return List.of();
        }
    }

    @ModuleApi
    public interface PublishedType {
        record InternalNested(String name) {}
    }

    public record UsesPort(TokenVerifier verifier) {}

    public static final class SelectsAdapter {
        Supplier<TokenVerifier> factory() {
            return LocalVerifier::new;
        }
    }
}
