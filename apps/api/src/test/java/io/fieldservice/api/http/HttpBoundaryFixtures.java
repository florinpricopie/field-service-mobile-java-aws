package io.fieldservice.api.http;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.mongodb.MongoException;
import io.fieldservice.api.auth.AuthBoundaryFixtures.PublishedType.InternalNested;
import io.fieldservice.api.auth.adapter.out.mongo.MongoAccountReadRepository;
import io.fieldservice.api.auth.application.port.in.AuthorizationUseCase;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository.Credentials;
import io.fieldservice.api.auth.domain.Account;
import io.fieldservice.api.company.domain.CompanyOrder;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.domain.TechnicianProfile;
import io.fieldservice.api.workorders.adapter.out.r2.R2StorageService;
import io.fieldservice.api.workorders.application.complete.ReportCompletionRules;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import io.fieldservice.api.workorders.application.query.ListWorkOrdersQuery;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import software.amazon.awssdk.core.exception.SdkException;

import java.util.List;
import java.util.function.Supplier;

public final class HttpBoundaryFixtures {
    private HttpBoundaryFixtures() {}

    public static final class ConstructsOperation {
        public ListWorkOrdersQuery inbox() {
            return new ListWorkOrdersQuery(null);
        }
    }

    public static final class LooksUpOperationDuringRequest {
        public AuthorizationUseCase handleRequest() {
            return LambdaComposition.company().access();
        }
    }

    public static final class LooksUpOperationInHelperConstructor {
        public LooksUpOperationInHelperConstructor() {
            LambdaComposition.company().access();
        }
    }

    public static final class CapturesWiringReference implements RequestHandler<Object, AuthorizationUseCase> {
        private final Supplier<LambdaComposition.Company> authorization;

        public CapturesWiringReference() {
            authorization = LambdaComposition::company;
        }

        @Override
        public AuthorizationUseCase handleRequest(Object request, Context context) {
            return authorization.get().access();
        }
    }

    public interface CredentialSignature {
        List<Credentials> credentials();
    }

    public interface AccountSignature {
        Account account();
    }

    public interface PhotoStorageSignature {
        PhotoStorage storage();
    }

    public record RosterRepository(TechnicianReadRepository reads) {}

    public interface ReportCompletionRulesSignature {
        ReportCompletionRules rules();
    }

    public interface CompanyOrderSignature {
        List<CompanyOrder> orders();
    }

    public interface TechnicianProfileSignature {
        List<TechnicianProfile> technicians();
    }

    public interface WorkOrderStateSignature {
        WorkOrderState state();
    }

    public interface R2AdapterSignature {
        R2StorageService storage();
    }

    public interface MongoAdapterSignature {
        MongoAccountReadRepository accounts();
    }

    public interface MongoDriverSignature {
        MongoException failure();
    }

    public interface StorageSdkSignature {
        SdkException failure();
    }

    public interface NestedInternalSignature {
        InternalNested internal();
    }
}
