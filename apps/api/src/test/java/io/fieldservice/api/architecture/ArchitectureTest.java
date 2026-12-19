package io.fieldservice.api.architecture;

import com.auth0.jwt.algorithms.Algorithm;
import com.mongodb.client.MongoCollection;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.http.HttpBoundaryFixtures;
import io.fieldservice.api.http.company.CrossFeatureHttpFixture;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderReadRepository;
import io.fieldservice.api.workorders.application.ApplicationFixtures;
import io.fieldservice.api.workorders.application.assign.AssignWorkOrderCommand;
import io.fieldservice.api.workorders.application.complete.CompleteWorkOrderCommand;
import io.fieldservice.api.workorders.application.port.in.AssignWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.domain.DomainFixtures;
import org.bouncycastle.crypto.generators.SCrypt;
import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ArchitectureTest {
    private static final String ROOT = "io.fieldservice.api";
    private static final String STORAGE_ADAPTER = ROOT + ".workorders.adapter.out.r2..";
    private static final String JWT_ADAPTER = ROOT + ".auth.adapter.out.jwt..";
    private static final String SCRYPT_ADAPTER = ROOT + ".auth.adapter.out.scrypt..";
    private static final String[] INFRASTRUCTURE = {
            "com.mongodb..", "org.bson..", "java.sql..", "javax.sql..", "java.net..", "com.amazonaws..",
            "software.amazon.awssdk..", "com.fasterxml.jackson..", "com.auth0..", "org.bouncycastle..",
            "org.apache.commons.fileupload2..", "javax.imageio..", ROOT + ".http..", ROOT + ".composition..", ROOT + ".*.adapter.."
    };
    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages(ROOT);

    private static final ArchRule PURE_RULES = noClasses().that().haveNameMatching(".+Rules(\\$.*)?")
            .should().dependOnClassesThat().resideInAnyPackage(INFRASTRUCTURE)
            .orShould().dependOnClassesThat().resideInAPackage(ROOT + ".*.application.port..")
            .orShould().dependOnClassesThat().haveFullyQualifiedName(ROOT + ".technician.contract.TechnicianDirectory")
            .orShould().dependOnClassesThat()
                    .haveNameMatching(".+(Command|Query|Repository|PhotoStorage|PasswordVerifier|TokenIssuer|TokenVerifier)(\\$.*)?")
            .allowEmptyShould(false);

    private static final ArchRule QUERIES_USE_READ_PORTS = noClasses()
            .that().haveNameMatching(".+Query(\\$.*)?")
            .or().resideInAPackage(ROOT + ".*.application.query..")
            .should().dependOnClassesThat().haveNameMatching(".+(Command|Writer|WriteRepository|PhotoStorage|(Assign|Claim|Complete|Start)WorkOrderUseCase)(\\$.*)?")
            .orShould().dependOnClassesThat().resideInAnyPackage(INFRASTRUCTURE)
            .orShould().callMethod(PhotoStorage.class, "put", String.class, byte[].class, String.class)
            .orShould().callMethod(PhotoStorage.class, "delete", String.class)
            .allowEmptyShould(false);

    private static final String HTTP = ROOT + ".http";
    private static final List<String> HTTP_FEATURES = List.of("auth", "company", "system", "technician", "workorders");
    private static final DescribedPredicate<JavaClass> OUTSIDE_COMPOSITION = DescribedPredicate.describe(
            "are outside the Lambda composition types", type -> !type.isEquivalentTo(LambdaComposition.class));
    private static final ArchRule HTTP_AVOIDS_OUTBOUND_INFRASTRUCTURE = noClasses().that().resideInAPackage(HTTP + "..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + ".*.application.port.out..", ROOT + ".*.adapter..",
                    "com.mongodb..", "org.bson..", "java.sql..",
                    "javax.sql..", "software.amazon.awssdk..", "com.auth0..", "org.bouncycastle..")
            .allowEmptyShould(false);

    private static final ArchRule MONGO_IN_ADAPTERS_AND_COMPOSITION = noClasses().that()
            .resideOutsideOfPackages(ROOT + ".shared.adapter.mongo..", ROOT + ".auth.adapter.out.mongo..",
                    ROOT + ".company.adapter.out.mongo..", ROOT + ".technician.adapter.out.mongo..",
                    ROOT + ".workorders.adapter.out.mongo..")
            .and(OUTSIDE_COMPOSITION)
            .should().dependOnClassesThat().resideInAnyPackage("com.mongodb..", "org.bson..", ROOT + ".shared.adapter.mongo..")
            .allowEmptyShould(false);

    @Test
    void modulesHaveNoDependencyCycles() {
        slices().matching(ROOT + ".(*)..").should().beFreeOfCycles()
                .allowEmptyShould(false).check(PRODUCTION);
    }

    @Test
    void exactPackagesHaveNoDependencyCycles() {
        slices().assignedFrom(new SliceAssignment() {
            @Override
            public SliceIdentifier getIdentifierOf(JavaClass type) {
                return SliceIdentifier.of(type.getPackageName());
            }

            @Override
            public String getDescription() {
                return "exact production packages";
            }
        }).should().beFreeOfCycles().allowEmptyShould(false).check(PRODUCTION);
    }

    @Test
    void domainAndApplicationStayIndependentOfInfrastructure() {
        noClasses().that().resideInAnyPackage(ROOT + ".shared", ROOT + ".workorders", ROOT + ".*.contract..",
                        ROOT + ".*.domain..", ROOT + ".*.application..")
                .should().dependOnClassesThat().resideInAnyPackage(INFRASTRUCTURE)
                .allowEmptyShould(false).check(PRODUCTION);
    }

    private static ArchRule domainDependencies(String module) {
        String domain = ROOT + "." + module + ".domain..";
        return classes().that().resideInAPackage(domain)
                .should().onlyDependOnClassesThat().resideInAnyPackage(domain, "java.lang..", "java.time..", "java.util..")
                .allowEmptyShould(false);
    }

    private static ArchRule applicationDependencies(String feature) {
        String module = ROOT + "." + feature;
        // ModuleBoundariesTest checks individual exports and allowed directions between features.
        return classes().that().resideInAPackage(module + ".application..")
                .should().onlyDependOnClassesThat().resideInAnyPackage("java.lang..", "java.time..", "java.util..",
                        module + ".application..", module + ".domain..", ROOT + ".*.contract..", ROOT + ".shared")
                .allowEmptyShould(false);
    }

    @Test
    void domainsStayLocalAndApplicationsUseOnlyCorePackages() {
        for (String feature : List.of("auth", "company", "technician", "workorders")) {
            domainDependencies(feature).check(PRODUCTION);
            applicationDependencies(feature).check(PRODUCTION);
        }
    }

    @Test
    void coreChecksInspectGenericTypesAndMethodCalls() {
        var importer = new ClassFileImporter();
        var domain = domainDependencies("workorders");
        domain.check(importer.importClasses(DomainFixtures.LocalState.class));
        assertForbidden(domain, DomainFixtures.ForeignIdentity.class, "ManagerIdentity");
        assertForbidden(domain, DomainFixtures.ApplicationPort.class, "PhotoLinkSigner");

        var application = applicationDependencies("workorders");
        application.check(importer.importClasses(ApplicationFixtures.Read.class));
        assertForbidden(application, ApplicationFixtures.FileSignature.class, "java.nio.file.Path");
        assertForbidden(application, ApplicationFixtures.FileAccess.class, "Files.exists");
    }

    private static void assertForbidden(ArchRule rule, Class<?> fixture, String dependency) {
        var report = rule.evaluate(new ClassFileImporter().importClasses(fixture)).getFailureReport();
        assertTrue(report.getDetails().stream().anyMatch(detail -> detail.contains(dependency)), report::toString);
    }

    @Test
    void businessRulesStayIndependentOfInfrastructureAndUseCases() {
        PURE_RULES.check(PRODUCTION);
    }

    @Test
    void httpTypesIncludingResponseDtosAvoidDriversSdkAndOutboundAdapters() {
        HTTP_AVOIDS_OUTBOUND_INFRASTRUCTURE.check(PRODUCTION);
        var importer = new ClassFileImporter();
        for (Class<?> fixture : List.of(HttpBoundaryFixtures.MongoDriverSignature.class,
                HttpBoundaryFixtures.StorageSdkSignature.class, HttpBoundaryFixtures.R2AdapterSignature.class)) {
            assertTrue(HTTP_AVOIDS_OUTBOUND_INFRASTRUCTURE.evaluate(importer.importClasses(fixture)).hasViolation(),
                    fixture.getSimpleName());
        }
    }

    @Test
    void outboundLibrariesStayInsideTheirAdaptersAndMongoComposition() {
        MONGO_IN_ADAPTERS_AND_COMPOSITION.check(PRODUCTION);
        var storage = libraryInAdapter("software.amazon.awssdk..", STORAGE_ADAPTER);
        var jwt = libraryInAdapter("com.auth0..", JWT_ADAPTER);
        var password = libraryInAdapter("org.bouncycastle..", SCRYPT_ADAPTER);
        for (var rule : List.of(storage, jwt, password)) {
            rule.check(PRODUCTION);
        }

        var importer = new ClassFileImporter();
        assertTrue(MONGO_IN_ADAPTERS_AND_COMPOSITION.evaluate(importer.importClasses(DriverDependentQuery.class)).hasViolation());
        assertTrue(storage.evaluate(importer.importClasses(HttpBoundaryFixtures.StorageSdkSignature.class)).hasViolation());
        var securityLibraryDependencies = importer.importClasses(SecurityLibrarySignature.class);
        assertTrue(jwt.evaluate(securityLibraryDependencies).hasViolation());
        assertTrue(password.evaluate(securityLibraryDependencies).hasViolation());
    }

    private static ArchRule libraryInAdapter(String library, String adapter) {
        return noClasses().that().resideOutsideOfPackage(adapter)
                .should().dependOnClassesThat().resideInAPackage(library)
                .allowEmptyShould(false);
    }

    @Test
    void httpFeaturesUseSharedHttpCodeWithoutDependingOnOtherFeatures() {
        for (String feature : HTTP_FEATURES) {
            httpFeatureIsolation(feature).check(PRODUCTION);
        }
        String[] featurePackages = HTTP_FEATURES.stream().map(feature -> HTTP + "." + feature + "..")
                .toArray(String[]::new);
        noClasses().that().resideInAPackage(HTTP + ".common..")
                .should().dependOnClassesThat().resideInAnyPackage(featurePackages)
                .allowEmptyShould(false).check(PRODUCTION);

        var fixture = new ClassFileImporter().importClasses(CrossFeatureHttpFixture.class);
        assertTrue(httpFeatureIsolation("company").evaluate(fixture).hasViolation());
    }

    private static ArchRule httpFeatureIsolation(String feature) {
        String[] otherFeatures = HTTP_FEATURES.stream().filter(other -> !other.equals(feature))
                .map(other -> HTTP + "." + other + "..").toArray(String[]::new);
        return noClasses().that().resideInAPackage(HTTP + "." + feature + "..")
                .should().dependOnClassesThat().resideInAnyPackage(otherFeatures).allowEmptyShould(false);
    }

    @Test
    void publicContractsStayIndependentOfApplicationAndAdapters() {
        for (String module : List.of(ROOT + ".auth", ROOT + ".company", ROOT + ".technician", ROOT + ".workorders")) {
            noClasses().that().resideInAPackage(module + ".contract..")
                    .should().dependOnClassesThat().resideInAnyPackage(module + ".application..", module + ".domain..",
                            module + ".adapter..")
                    .allowEmptyShould(false).check(PRODUCTION);
        }
    }

    @Test
    void repositoryInterfacesStayIndependentOfResponseDtos() {
        noClasses().that().areInterfaces().and().resideInAnyPackage(ROOT + ".*.application.port.out..")
                .should().dependOnClassesThat().resideInAPackage(ROOT + ".*.contract.dto..")
                .allowEmptyShould(false).check(PRODUCTION);
    }

    @Test
    void queriesKeepCommandsWritePortsAndInfrastructureOutOfTheirDependencies() {
        QUERIES_USE_READ_PORTS.check(PRODUCTION);
    }

    @Test
    void rulesCatchForbiddenDependenciesEvenInSignatures() {
        var importer = new ClassFileImporter();
        for (Class<?> fixture : List.of(DatabaseRules.class, PortDependentRules.class, SigningDependentRules.class,
                NestedRules.RepositoryDependency.class)) {
            assertTrue(PURE_RULES.evaluate(importer.importClasses(fixture)).hasViolation(), fixture.getSimpleName());
        }
        var readPortResult = QUERIES_USE_READ_PORTS.evaluate(importer.importClasses(ReadPortQuery.class));
        assertFalse(readPortResult.hasViolation(), () -> readPortResult.getFailureReport().toString());
        for (Class<?> fixture : List.of(CommandDependentQuery.class, PublicCommandDependentQuery.class,
                CommandPortQuery.class, RepositoryDependentQuery.class, GenericWriterDependentQuery.class, StorageDependentQuery.class,
                AdapterDependentQuery.class, DriverDependentQuery.class)) {
            assertTrue(QUERIES_USE_READ_PORTS.evaluate(importer.importClasses(fixture)).hasViolation(),
                    fixture.getSimpleName());
        }
    }

    private record DatabaseRules(Document order) {}

    private record PortDependentRules(WorkOrderReadRepository reads) {}

    private record SigningDependentRules(PhotoStorage storage) {}

    private static final class NestedRules {
        private record RepositoryDependency(WorkOrderReadRepository reads) {}
    }

    private record SecurityLibrarySignature(Algorithm jwt, SCrypt password) {}

    private record ReadPortQuery(WorkOrderReadRepository reads) {}

    private record CommandDependentQuery(CompleteWorkOrderCommand command) {}

    private record PublicCommandDependentQuery(AssignWorkOrderCommand command) {}

    private record CommandPortQuery(AssignWorkOrderUseCase command) {}

    private record RepositoryDependentQuery(WorkOrderWriteRepository writes) {}

    private record GenericWriterDependentQuery(Supplier<WorkOrderWriteRepository> writes) {}

    private record StorageDependentQuery(PhotoStorage storage) {
        void delete(String key) {
            storage.delete(key);
        }
    }

    private record AdapterDependentQuery(MongoWorkOrderReadRepository reads) {}

    private record DriverDependentQuery(MongoCollection<Document> orders) {}
}
