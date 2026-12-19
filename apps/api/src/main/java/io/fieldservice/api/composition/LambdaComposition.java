package io.fieldservice.api.composition;

import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.auth.adapter.out.jwt.JwtTokens;
import io.fieldservice.api.auth.adapter.out.mongo.MongoAccountReadRepository;
import io.fieldservice.api.auth.adapter.out.scrypt.ScryptPasswords;
import io.fieldservice.api.auth.application.authorization.AuthorizationService;
import io.fieldservice.api.auth.application.port.in.AuthorizationUseCase;
import io.fieldservice.api.auth.application.port.in.SignInUseCase;
import io.fieldservice.api.auth.application.signin.SignInCommand;
import io.fieldservice.api.company.adapter.out.mongo.MongoCompanyReadRepository;
import io.fieldservice.api.company.application.port.in.GetCompanyWorkOrderUseCase;
import io.fieldservice.api.company.application.port.in.ListCompanyWorkUseCase;
import io.fieldservice.api.company.application.query.ListCompanyWorkQuery;
import io.fieldservice.api.company.application.query.StateCompanyWorkOrderQuery;
import io.fieldservice.api.shared.adapter.mongo.MongoAccess;
import io.fieldservice.api.technician.adapter.out.mongo.MongoTechnicianReadRepository;
import io.fieldservice.api.technician.application.query.TechnicianDirectoryQuery;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderReadRepository;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderWriteRepository;
import io.fieldservice.api.workorders.adapter.out.r2.R2StorageService;
import io.fieldservice.api.workorders.application.assign.AssignWorkOrderCommand;
import io.fieldservice.api.workorders.application.claim.ClaimWorkOrderCommand;
import io.fieldservice.api.workorders.application.complete.CompleteWorkOrderCommand;
import io.fieldservice.api.workorders.application.port.in.AssignWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.ClaimWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.CompleteWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.GetWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.ListWorkOrdersUseCase;
import io.fieldservice.api.workorders.application.port.in.StartWorkOrderUseCase;
import io.fieldservice.api.workorders.application.query.ListWorkOrdersQuery;
import io.fieldservice.api.workorders.application.query.StateWorkOrderQuery;
import io.fieldservice.api.workorders.application.start.StartWorkOrderCommand;

public final class LambdaComposition {
    private LambdaComposition() {}

    public static Runnable health() {
        var database = MongoAccess.fromEnvironment();
        return () -> MongoAccess.ping(database);
    }

    public static SignInUseCase signIn() {
        var accounts = new MongoAccountReadRepository(MongoAccess.collection(MongoAccess.fromEnvironment(), "users"));
        return new SignInCommand(accounts, new ScryptPasswords(), JwtTokens.fromEnvironment());
    }

    public record Company(AuthorizationUseCase access, ListCompanyWorkUseCase list, GetCompanyWorkOrderUseCase state) {}

    public static Company company() {
        var database = MongoAccess.fromEnvironment();
        var reads = new MongoCompanyReadRepository(database);
        return new Company(authorization(database), new ListCompanyWorkQuery(reads),
                new StateCompanyWorkOrderQuery(reads, directory(database)));
    }

    public record Technician(AuthorizationUseCase access, TechnicianDirectory technicians) {}

    public static Technician technician() {
        var database = MongoAccess.fromEnvironment();
        return new Technician(authorization(database), directory(database));
    }

    public record WorkOrders(AuthorizationUseCase access, ListWorkOrdersUseCase list, GetWorkOrderUseCase state,
                             ClaimWorkOrderUseCase claim, AssignWorkOrderUseCase assign, StartWorkOrderUseCase start,
                             CompleteWorkOrderUseCase complete) {}

    public static WorkOrders workOrders() {
        var database = MongoAccess.fromEnvironment();
        var reads = new MongoWorkOrderReadRepository(database);
        var writes = new MongoWorkOrderWriteRepository(MongoAccess.collection(database, "workOrders"));
        var storage = new R2StorageService();
        return new WorkOrders(authorization(database), new ListWorkOrdersQuery(reads),
                new StateWorkOrderQuery(reads, storage), new ClaimWorkOrderCommand(reads, writes),
                new AssignWorkOrderCommand(reads, writes, directory(database)), new StartWorkOrderCommand(reads, writes),
                new CompleteWorkOrderCommand(reads, writes, storage));
    }

    private static AuthorizationUseCase authorization(MongoDatabase database) {
        var accounts = new MongoAccountReadRepository(MongoAccess.collection(database, "users"));
        return new AuthorizationService(accounts, JwtTokens.fromEnvironment());
    }

    private static TechnicianDirectory directory(MongoDatabase database) {
        return new TechnicianDirectoryQuery(new MongoTechnicianReadRepository(MongoAccess.collection(database, "users")));
    }
}
