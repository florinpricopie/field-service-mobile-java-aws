package io.fieldservice.api.architecture;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaConstructorReference;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.fieldservice.api.auth.AuthBoundaryFixtures;
import io.fieldservice.api.auth.adapter.out.jwt.JwtTokens;
import io.fieldservice.api.auth.adapter.out.mongo.MongoAccountReadRepository;
import io.fieldservice.api.auth.adapter.out.scrypt.ScryptPasswords;
import io.fieldservice.api.auth.application.authorization.AuthorizationService;
import io.fieldservice.api.auth.application.port.in.AuthorizationUseCase;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository;
import io.fieldservice.api.auth.application.port.out.PasswordVerifier;
import io.fieldservice.api.auth.application.port.out.TokenIssuer;
import io.fieldservice.api.auth.application.port.out.TokenVerifier;
import io.fieldservice.api.auth.application.signin.SignInCommand;
import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.company.CompanyBoundaryFixtures;
import io.fieldservice.api.company.adapter.out.mongo.MongoCompanyReadRepository;
import io.fieldservice.api.company.application.port.out.CompanyReadRepository;
import io.fieldservice.api.company.application.query.ListCompanyWorkQuery;
import io.fieldservice.api.company.application.query.StateCompanyWorkOrderQuery;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.http.CompositionBoundaryFixtures;
import io.fieldservice.api.http.HttpBoundaryFixtures;
import io.fieldservice.api.http.auth.AuthHandler;
import io.fieldservice.api.http.company.CompanyHandler;
import io.fieldservice.api.http.company.CrossFeatureHttpFixture;
import io.fieldservice.api.http.system.HealthHandler;
import io.fieldservice.api.http.technician.TechnicianHandler;
import io.fieldservice.api.http.workorders.DeclaredWorkOrderContracts;
import io.fieldservice.api.http.workorders.WorkOrderHandler;
import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.shared.adapter.mongo.MongoAccess;
import io.fieldservice.api.technician.TechnicianBoundaryFixtures;
import io.fieldservice.api.technician.adapter.out.mongo.MongoTechnicianReadRepository;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.application.query.TechnicianDirectoryQuery;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.workorders.WorkOrderBoundaryFixtures;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderReadRepository;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderWriteRepository;
import io.fieldservice.api.workorders.adapter.out.r2.R2StorageService;
import io.fieldservice.api.workorders.application.assign.AssignWorkOrderCommand;
import io.fieldservice.api.workorders.application.claim.ClaimWorkOrderCommand;
import io.fieldservice.api.workorders.application.complete.CompleteWorkOrderCommand;
import io.fieldservice.api.workorders.application.port.out.PhotoLinkSigner;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.application.query.ListWorkOrdersQuery;
import io.fieldservice.api.workorders.application.query.StateWorkOrderQuery;
import io.fieldservice.api.workorders.application.start.StartWorkOrderCommand;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleBoundariesTest {
    private static final String ROOT = "io.fieldservice.api";
    private static final String AUTH = ROOT + ".auth";
    private static final String COMPANY = ROOT + ".company";
    private static final String TECHNICIAN = ROOT + ".technician";
    private static final String WORK_ORDERS = ROOT + ".workorders";
    private static final List<String> MODULES = List.of(AUTH, COMPANY, TECHNICIAN, WORK_ORDERS);
    private static final String HTTP = ROOT + ".http";

    private static final Set<String> IDENTITIES = Set.of(ManagerIdentity.class.getName(),
            TechnicianIdentity.class.getName());
    private static final Set<String> TECHNICIAN_CONTRACT = Set.of(TechnicianDirectory.class.getName(), Technician.class.getName());
    private static final Set<String> COMPANY_WORK_ORDER_CONTRACT = Set.of(WorkOrderSummary.class.getName(), WorkOrderFailure.class.getName(), WorkOrderFailure.Kind.class.getName());
    private static final String COMPOSITION = ROOT + ".composition";
    private static final Map<String, String> HANDLER_FACTORIES = Map.of(
            AuthHandler.class.getName(), "signIn",
            CompanyHandler.class.getName(), "company",
            TechnicianHandler.class.getName(), "technician",
            WorkOrderHandler.class.getName(), "workOrders",
            HealthHandler.class.getName(), "health");
    private static final Map<String, String> HANDLER_PORTS = Map.of(
            CompanyHandler.class.getName(), LambdaComposition.Company.class.getName(),
            TechnicianHandler.class.getName(), LambdaComposition.Technician.class.getName(),
            WorkOrderHandler.class.getName(), LambdaComposition.WorkOrders.class.getName());
    private static final Set<String> AUTH_FACTORIES = Set.of("signIn", "authorization");

    private static final Map<String, WiringConstructor> WIRING_CONSTRUCTORS = Map.ofEntries(
            constructor("signIn", SignInCommand.class, AccountReadRepository.class, PasswordVerifier.class, TokenIssuer.class),
            constructor("authorization", AuthorizationService.class, AccountReadRepository.class, TokenVerifier.class),
            constructor(AUTH_FACTORIES, MongoAccountReadRepository.class, MongoCollection.class),
            constructor("signIn", ScryptPasswords.class),
            constructor("workOrders", MongoWorkOrderReadRepository.class, MongoDatabase.class),
            constructor("workOrders", MongoWorkOrderWriteRepository.class, MongoCollection.class),
            constructor("workOrders", ListWorkOrdersQuery.class, WorkOrderReadRepository.class),
            constructor("company", MongoCompanyReadRepository.class, MongoDatabase.class),
            constructor("company", ListCompanyWorkQuery.class, CompanyReadRepository.class),
            constructor("company", StateCompanyWorkOrderQuery.class, CompanyReadRepository.class, TechnicianDirectory.class),
            constructor("directory", MongoTechnicianReadRepository.class, MongoCollection.class),
            constructor("directory", TechnicianDirectoryQuery.class, TechnicianReadRepository.class),
            constructor("workOrders", ClaimWorkOrderCommand.class, WorkOrderReadRepository.class, WorkOrderWriteRepository.class),
            constructor("workOrders", AssignWorkOrderCommand.class, WorkOrderReadRepository.class,
                    WorkOrderWriteRepository.class, TechnicianDirectory.class),
            constructor("workOrders", StartWorkOrderCommand.class, WorkOrderReadRepository.class, WorkOrderWriteRepository.class),
            constructor("workOrders", CompleteWorkOrderCommand.class, WorkOrderReadRepository.class,
                    WorkOrderWriteRepository.class, PhotoStorage.class),
            constructor("workOrders", StateWorkOrderQuery.class, WorkOrderReadRepository.class, PhotoLinkSigner.class),
            constructor("workOrders", R2StorageService.class));

    private static final ArchRule BOUNDARIES = boundariesFor(Map.of());

    @Test
    void productionUsesOnlyDeclaredModuleApisAcrossBoundaries() {
        BOUNDARIES.check(new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT));
    }

    @Test
    void businessModulesExportOnlyContractsAndInboundInterfaces() {
        var production = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(MODULES.toArray(String[]::new));
        for (String module : MODULES) {
            classes().that().resideInAPackage(module + "..").and().areAnnotatedWith(ModuleApi.class)
                    .should(new ArchCondition<JavaClass>("be a contract or an inbound interface") {
                        @Override
                        public void check(JavaClass type, ConditionEvents events) {
                            boolean approvedPackage = isIn(type, module + ".contract")
                                    || (isIn(type, module + ".application.port.in") && type.isInterface());
                            if (!isPubliclyVisible(type) || !approvedPackage) {
                                events.add(SimpleConditionEvent.violated(type, type.getName() + " is not a public module export"));
                            }
                        }
                    }).allowEmptyShould(false).check(production);
        }
    }

    @Test
    void acceptsDeclaredContractsAndTheTwoAuthIdentities() {
        var fixtures = new ClassFileImporter().importClasses(DeclaredWorkOrderContracts.class,
                WorkOrderBoundaryFixtures.Identities.class);
        var result = BOUNDARIES.evaluate(fixtures);
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    @Test
    void rejectsHttpDependenciesOnInternalContractsAndAdapters() {
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.CredentialSignature.class, "AccountReadRepository$Credentials");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.AccountSignature.class, "auth.domain.Account");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.PhotoStorageSignature.class, "PhotoStorage");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.ReportCompletionRulesSignature.class, "ReportCompletionRules");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.CompanyOrderSignature.class, "CompanyOrder");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.TechnicianProfileSignature.class, "TechnicianProfile");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.WorkOrderStateSignature.class, "WorkOrderState");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.R2AdapterSignature.class, "R2StorageService");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.MongoAdapterSignature.class, "MongoAccountReadRepository");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.NestedInternalSignature.class, "PublishedType$InternalNested");
    }

    @Test
    void enforcesTheDirectionAndScopeOfAuthDependencies() {
        assertViolation(BOUNDARIES, AuthBoundaryFixtures.WorkOrderSignature.class, "WorkOrderSummary");
        assertViolation(BOUNDARIES, WorkOrderBoundaryFixtures.SignInSignature.class, "SignInCommand");
    }

    @Test
    void companyAndWorkOrdersShareOnlyTheApprovedReadTypes() {
        var fixtures = new ClassFileImporter().importClasses(CompanyBoundaryFixtures.ReadContracts.class,
                WorkOrderBoundaryFixtures.TechnicianContract.class);
        var result = BOUNDARIES.evaluate(fixtures);
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());

        assertViolation(BOUNDARIES, CompanyBoundaryFixtures.WorkOrderWriter.class, "WorkOrderWriteRepository");
        assertViolation(BOUNDARIES, CompanyBoundaryFixtures.WorkOrderCommand.class, "ClaimWorkOrderCommand");
        assertViolation(BOUNDARIES, WorkOrderBoundaryFixtures.CompanyQuery.class, "ListCompanyWorkQuery");
        assertViolation(BOUNDARIES, CompanyBoundaryFixtures.RosterRepository.class, "TechnicianReadRepository");
        assertViolation(BOUNDARIES, CompanyBoundaryFixtures.Profiles.class, "TechnicianProfile");
        assertViolation(BOUNDARIES, CompanyBoundaryFixtures.ProfileMapping.class, "TechnicianProfileMapper");
        assertViolation(BOUNDARIES, CompanyBoundaryFixtures.DirectoryImplementation.class, "TechnicianDirectoryQuery");
        assertViolation(BOUNDARIES, WorkOrderBoundaryFixtures.RosterRepository.class, "TechnicianReadRepository");
        assertViolation(BOUNDARIES, WorkOrderBoundaryFixtures.Profiles.class, "TechnicianProfile");
        assertViolation(BOUNDARIES, WorkOrderBoundaryFixtures.ProfileMapping.class, "TechnicianProfileMapper");
        assertViolation(BOUNDARIES, WorkOrderBoundaryFixtures.DirectoryImplementation.class, "TechnicianDirectoryQuery");
        assertViolation(BOUNDARIES, TechnicianBoundaryFixtures.CompanyContract.class, "CompanyWork");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.RosterRepository.class, "TechnicianReadRepository");
        assertViolation(BOUNDARIES, CrossFeatureHttpFixture.WorkOrderCommand.class, "ClaimWorkOrderCommand");
    }

    @Test
    void companyHttpCannotCallTheWorkOrderPortEvenThoughItIsExported() {
        assertViolation(BOUNDARIES, CrossFeatureHttpFixture.WorkOrderPort.class, "ClaimWorkOrderUseCase");
    }

    @Test
    void rejectsAnInternalTypeInAnExportedSignature() {
        assertViolation(BOUNDARIES, AuthBoundaryFixtures.LeakingOperation.class,
                "AccountReadRepository$Credentials in an exported signature");
        assertViolation(BOUNDARIES, AuthBoundaryFixtures.LeakingTypeBound.class,
                "auth.domain.Account in an exported signature");
    }

    @Test
    void onlyTheApprovedCompositionCanConstructWiredOperations() {
        assertViolation(BOUNDARIES, TechnicianBoundaryFixtures.ConstructsDirectory.class, "outside the constructor allowlist");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.ConstructsOperation.class, "outside the constructor allowlist");
    }

    @Test
    void httpCannotLookUpDependenciesDuringARequest() {
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.LooksUpOperationDuringRequest.class,
                "uses infrastructure outside Lambda composition");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.LooksUpOperationInHelperConstructor.class,
                "uses infrastructure outside Lambda composition");
        assertViolation(BOUNDARIES, HttpBoundaryFixtures.CapturesWiringReference.class,
                "uses infrastructure outside Lambda composition");
    }

    @Test
    void wiringMayConstructApprovedTypesWithoutUsingOrExposingThem() {
        Class<?> allowed = CompositionBoundaryFixtures.ConstructsAdapter.class;
        var result = adapterFixtureRule(allowed).evaluate(new ClassFileImporter().importClasses(allowed));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
        assertViolation(BOUNDARIES, allowed, "MongoAccountReadRepository");

        Class<?> invokesMethod = CompositionBoundaryFixtures.CallsAdapter.class;
        assertViolation(adapterFixtureRule(invokesMethod), invokesMethod, "findById");
        Class<?> leaksAdapter = CompositionBoundaryFixtures.ExposesAdapter.class;
        assertViolation(adapterFixtureRule(leaksAdapter), leaksAdapter, "public composition signature");
        Class<?> leaksDriver = CompositionBoundaryFixtures.ExposesDriver.class;
        assertViolation(adapterFixtureRule(leaksDriver), leaksDriver, "MongoCollection in a public composition signature");
    }

    @Test
    void evenNewOutboundAdaptersRequireExplicitComposition() {
        BOUNDARIES.check(new ClassFileImporter().importClasses(AuthBoundaryFixtures.UsesPort.class));
        assertViolation(BOUNDARIES, AuthBoundaryFixtures.SelectsAdapter.class, "outside the constructor allowlist");
    }

    private static ArchRule adapterFixtureRule(Class<?> wiringClass) {
        return boundariesFor(Map.of(wiringClass.getName(), MongoAccountReadRepository.class.getName()));
    }

    private static ArchRule boundariesFor(Map<String, String> fixtureConstructors) {
        return classes().should(new ArchCondition<JavaClass>("respect the business module APIs") {
            @Override
            public void check(JavaClass source, ConditionEvents events) {
                String fixtureTarget = fixtureConstructors.get(source.getName());
                boolean wiring = isIn(source, COMPOSITION) || fixtureTarget != null;
                for (Dependency dependency : source.getDirectDependenciesFromSelf()) {
                    if (!allowsDependency(source, dependency.getTargetClass(), fixtureTarget)) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
                checkAccess(source, wiring, fixtureTarget, events);
                if (wiring || source.isAnnotatedWith(ModuleApi.class) || isWiredApplicationType(source)
                        || HANDLER_FACTORIES.containsKey(source.getName())) {
                    checkPublicSignatures(source, wiring, events);
                }
            }
        }).allowEmptyShould(false);
    }

    private static boolean allowsDependency(JavaClass source, JavaClass dependency, String fixtureTarget) {
        JavaClass target = dependency.isArray() ? dependency.getBaseComponentType() : dependency;
        String sourceModule = moduleOf(source);
        String targetModule = moduleOf(target);
        if (isIn(target, COMPOSITION)) {
            return isIn(source, COMPOSITION)
                    || (target.isEquivalentTo(LambdaComposition.class) && HANDLER_FACTORIES.containsKey(source.getName()))
                    || target.getName().equals(HANDLER_PORTS.get(source.getName()));
        }
        if (isIn(target, HTTP) && (sourceModule != null || isIn(source, COMPOSITION))) {
            return false;
        }
        if (target.isEquivalentTo(JwtTokens.class)) {
            return isIn(source, ROOT + ".auth.adapter.out.jwt") || source.isEquivalentTo(LambdaComposition.class);
        }
        if (WIRING_CONSTRUCTORS.containsKey(target.getName())) {
            return source.equals(target) || source.isEquivalentTo(LambdaComposition.class)
                    || target.getName().equals(fixtureTarget);
        }
        if (isOutboundAdapter(target)) {
            return source.equals(target);
        }
        if (targetModule == null || targetModule.equals(sourceModule)) {
            return true;
        }

        String name = target.getName();
        boolean exported = target.isAnnotatedWith(ModuleApi.class);
        if (sourceModule != null) {
            return exported && switch (targetModule) {
                case AUTH -> IDENTITIES.contains(name);
                case TECHNICIAN -> (COMPANY.equals(sourceModule) || WORK_ORDERS.equals(sourceModule))
                        && TECHNICIAN_CONTRACT.contains(name);
                case WORK_ORDERS -> COMPANY.equals(sourceModule) && COMPANY_WORK_ORDER_CONTRACT.contains(name);
                default -> false;
            };
        }
        if (isIn(source, HTTP) && (isIn(target, targetModule + ".application")
                || target.isEquivalentTo(TechnicianDirectory.class))) {
            return exported && (target.isEquivalentTo(AuthorizationUseCase.class)
                    || isIn(source, HTTP + targetModule.substring(ROOT.length())));
        }
        return exported;
    }

    private static void checkAccess(JavaClass source, boolean wiring, String fixtureTarget, ConditionEvents events) {
        var accesses = new HashSet<>(source.getAccessesFromSelf());
        accesses.addAll(source.getMethodReferencesFromSelf());
        accesses.addAll(source.getConstructorReferencesFromSelf());
        for (JavaAccess<?> access : accesses) {
            JavaClass target = access.getTarget().getOwner();
            boolean constructing = access instanceof JavaConstructorCall || access instanceof JavaConstructorReference;
            boolean selectingAdapter = constructing && !source.equals(target) && isOutboundAdapter(target);
            if (isIn(source, HTTP) && (isIn(target, COMPOSITION) || target.isEquivalentTo(MongoAccess.class)
                    || target.isEquivalentTo(JwtTokens.class) || isIn(target, "com.mongodb") || isIn(target, "org.bson"))) {
                if (!isHandlerBootstrap(source, access)) {
                    events.add(SimpleConditionEvent.violated(access, access.getDescription()
                            + " uses infrastructure outside Lambda composition"));
                }
            } else if (wiring && (target.isEquivalentTo(MongoAccess.class) || target.isEquivalentTo(JwtTokens.class)
                    || isIn(target, "com.mongodb") || isIn(target, "org.bson"))) {
                if (!isApprovedInfrastructureCall(source, access)) {
                    events.add(SimpleConditionEvent.violated(access, access.getDescription()
                            + " uses infrastructure outside Lambda composition"));
                }
            } else if (selectingAdapter || (constructing && isWiredApplicationType(target))
                    || (wiring && isInternalModuleType(target))) {
                var approved = WIRING_CONSTRUCTORS.get(target.getName());
                boolean owner = source.isEquivalentTo(LambdaComposition.class) && approved != null
                        && approved.factories().contains(access.getOrigin().getName());
                boolean fixture = target.getName().equals(fixtureTarget) && access.getOrigin() instanceof JavaConstructor;
                if ((!owner && !fixture) || !isApprovedConstructor(access, target)) {
                    events.add(SimpleConditionEvent.violated(access, access.getDescription()
                            + " outside the constructor allowlist"));
                }
            }
        }
    }

    private static boolean isHandlerBootstrap(JavaClass source, JavaAccess<?> access) {
        if (!(access instanceof JavaMethodCall) || !(access.getOrigin() instanceof JavaConstructor constructor)) {
            return false;
        }
        JavaClass target = access.getTarget().getOwner();
        if (target.isEquivalentTo(LambdaComposition.class)) {
            return constructor.getRawParameterTypes().isEmpty()
                    && access.getTarget().getName().equals(HANDLER_FACTORIES.get(source.getName()));
        }
        return target.getName().equals(HANDLER_PORTS.get(source.getName()))
                && constructor.getRawParameterTypes().equals(List.of(target))
                && constructor.getModifiers().contains(JavaModifier.PRIVATE);
    }

    private static boolean isApprovedInfrastructureCall(JavaClass source, JavaAccess<?> access) {
        if (!(access instanceof JavaMethodCall) || !source.isEquivalentTo(LambdaComposition.class)) {
            return false;
        }
        String factory = access.getOrigin().getName();
        String method = access.getTarget().getName();
        JavaClass target = access.getTarget().getOwner();
        if (target.isEquivalentTo(MongoAccess.class)) {
            return switch (method) {
                case "ping" -> factory.startsWith("lambda$health$") || factory.equals("health");
                case "fromEnvironment" -> HANDLER_FACTORIES.containsValue(factory);
                case "collection" -> Set.of("signIn", "authorization", "directory", "workOrders").contains(factory);
                default -> false;
            };
        }
        return target.isEquivalentTo(JwtTokens.class) && "fromEnvironment".equals(method)
                && AUTH_FACTORIES.contains(factory);
    }

    private static void checkPublicSignatures(JavaClass source, boolean wiring, ConditionEvents events) {
        source.getSuperclass().ifPresent(type -> checkSignatureType(source, type, source.getName(), wiring, events));
        source.getInterfaces().forEach(type -> checkSignatureType(source, type, source.getName(), wiring, events));
        source.getTypeParameters().forEach(type -> checkSignatureType(source, type, source.getName(), wiring, events));
        for (var codeUnit : source.getCodeUnits()) {
            if (!externallyVisible(codeUnit.getModifiers())) {
                continue;
            }
            String location = codeUnit.getDescription();
            checkSignatureType(source, codeUnit.getReturnType(), location, wiring, events);
            var approved = WIRING_CONSTRUCTORS.get(source.getName());
            if (isWiredApplicationType(source) && codeUnit instanceof JavaConstructor constructor
                    && approved != null && approved.matchesRawParameters(constructor)) {
                if (!approved.matchesParameterTypes(constructor)) {
                    events.add(SimpleConditionEvent.violated(constructor,
                            location + " has parameter types outside the constructor allowlist"));
                }
            } else {
                codeUnit.getParameterTypes().forEach(type -> checkSignatureType(source, type, location, wiring, events));
            }
            codeUnit.getTypeParameters().forEach(type -> checkSignatureType(source, type, location, wiring, events));
            codeUnit.getThrowsClause().getTypes()
                    .forEach(type -> checkSignatureType(source, type, location, wiring, events));
        }
        for (var field : source.getFields()) {
            if (externallyVisible(field.getModifiers())) {
                checkSignatureType(source, field.getType(), field.getDescription(), wiring, events);
            }
        }
    }

    private static boolean externallyVisible(Set<JavaModifier> modifiers) {
        return modifiers.contains(JavaModifier.PUBLIC) || modifiers.contains(JavaModifier.PROTECTED);
    }

    private static boolean isPubliclyVisible(JavaClass type) {
        return type.getModifiers().contains(JavaModifier.PUBLIC)
                && type.getEnclosingClass().map(ModuleBoundariesTest::isPubliclyVisible).orElse(true);
    }

    private static void checkSignatureType(JavaClass source, JavaType type, String location, boolean wiring,
                                           ConditionEvents events) {
        for (JavaClass rawType : type.getAllInvolvedRawTypes()) {
            JavaClass dependency = rawType.isArray() ? rawType.getBaseComponentType() : rawType;
            boolean contractType = dependency.isPrimitive() || dependency.getPackageName().startsWith("java.")
                    || (HANDLER_FACTORIES.containsKey(source.getName())
                        && isIn(dependency, "com.amazonaws.services.lambda.runtime"))
                    || (wiring && HANDLER_PORTS.containsValue(dependency.getName()))
                    || (dependency.isAnnotatedWith(ModuleApi.class) && allowsDependency(source, dependency, null));
            if (!contractType) {
                String boundary = wiring ? "a public composition signature" : "an exported signature";
                events.add(SimpleConditionEvent.violated(dependency, location
                        + " exposes " + dependency.getName() + " in " + boundary));
            }
        }
    }

    private static boolean isOutboundAdapter(JavaClass type) {
        String module = moduleOf(type);
        return module != null && !type.isInterface()
                && type.getAllRawInterfaces().stream().anyMatch(port -> isIn(port, module + ".application.port.out"));
    }

    private static boolean isWiredApplicationType(JavaClass type) {
        String module = moduleOf(type);
        return module != null && isIn(type, module + ".application")
                && (type.isAnnotatedWith(ModuleApi.class) || WIRING_CONSTRUCTORS.containsKey(type.getName()));
    }

    private static boolean isApprovedConstructor(JavaAccess<?> access, JavaClass target) {
        if (!(access instanceof JavaConstructorCall constructorCall)) {
            return false;
        }
        var parameters = constructorCall.getTarget().getRawParameterTypes().stream().map(JavaClass::getName).toList();
        return parameters.equals(WIRING_CONSTRUCTORS.get(target.getName()).parameters());
    }

    private static boolean isInternalModuleType(JavaClass type) {
        return moduleOf(type) != null && !type.isAnnotatedWith(ModuleApi.class);
    }

    private static String moduleOf(JavaClass type) {
        return MODULES.stream().filter(module -> isIn(type, module)).findFirst().orElse(null);
    }

    private static boolean isIn(JavaClass type, String packageName) {
        return type.getPackageName().equals(packageName) || type.getPackageName().startsWith(packageName + ".");
    }

    private static Map.Entry<String, WiringConstructor> constructor(String factory, Class<?> target, Class<?>... parameters) {
        return constructor(Set.of(factory), target, parameters);
    }

    private static Map.Entry<String, WiringConstructor> constructor(Set<String> factories, Class<?> target, Class<?>... parameters) {
        var types = Arrays.stream(parameters).map(Class::getName).toList();
        return Map.entry(target.getName(), new WiringConstructor(factories, types));
    }

    private record WiringConstructor(Set<String> factories, List<String> parameters) {
        boolean matchesRawParameters(JavaConstructor constructor) {
            return parameters.equals(constructor.getRawParameterTypes().stream().map(JavaClass::getName).toList());
        }

        boolean matchesParameterTypes(JavaConstructor constructor) {
            return parameters.equals(constructor.getParameterTypes().stream().map(JavaType::getName).toList());
        }
    }

    private static void assertViolation(ArchRule rule, Class<?> fixture, String expected) {
        var report = rule.evaluate(new ClassFileImporter().importClasses(fixture)).getFailureReport();
        assertTrue(report.getDetails().stream().anyMatch(detail -> detail.contains(expected)), report::toString);
    }
}
