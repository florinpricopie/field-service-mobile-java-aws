package io.fieldservice.api.shared.adapter.mongo;

import com.mongodb.MongoException;
import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.auth.adapter.out.mongo.MongoAccountReadRepository;
import io.fieldservice.api.company.adapter.out.mongo.MongoCompanyReadRepository;
import io.fieldservice.api.shared.PersistenceFailure;
import io.fieldservice.api.technician.adapter.out.mongo.MongoTechnicianReadRepository;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderReadRepository;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderWriteRepository;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class MongoFailureTranslationTest {
    private static final String ID = "100000000000000000000001";

    @Test
    void domainReadsTranslateFailuresDuringResultConsumption() {
        var cause = new MongoException("Connection details");
        var collection = failingReads(cause);
        var orders = new MongoWorkOrderReadRepository(database(collection, cause));
        var accounts = new MongoAccountReadRepository(collection);
        var companies = new MongoCompanyReadRepository(database(collection, cause));
        var roster = new MongoTechnicianReadRepository(collection);

        for (Executable read : List.<Executable>of(
                orders::inbox,
                () -> orders.incomingRequestExists(ID),
                () -> roster.technicians(ID),
                () -> roster.find(ID, ID),
                () -> companies.companyWork(ID),
                () -> companies.companyOrder(ID, ID),
                () -> orders.companyOrderExists(ID, ID),
                () -> orders.technicianOrders(ID),
                () -> orders.technicianOrder(ID, ID),
                () -> orders.technicianOrderExists(ID, ID),
                () -> orders.technicianOrderStatus(ID, ID),
                () -> accounts.findByEmail("test@example.test"),
                () -> accounts.findById(ID))) {
            assertTranslated(cause, read);
        }
    }

    @Test
    void conditionalWritesPropagateFailuresWithTheCause() {
        var cause = new MongoException("Write outcome unknown");
        var orders = new MongoWorkOrderWriteRepository(collection((proxy, method) -> {
            if (method.equals("findOneAndUpdate")) {
                throw cause;
            }
            throw new AssertionError(method);
        }));

        for (Executable write : List.<Executable>of(
                () -> orders.claim(ID, ID, ID),
                () -> orders.assign(ID, ID, ID, ID),
                () -> orders.start(ID, ID),
                () -> orders.complete(ID, ID, "Done", "report.jpg"))) {
            assertTranslated(cause, write);
        }
    }

    @Test
    void healthProbeTranslatesThePingFailure() {
        var cause = new MongoException("Connection details");
        assertTranslated(cause, () -> MongoAccess.ping(database(null, cause)));
    }

    private static void assertTranslated(MongoException cause, Executable operation) {
        var failure = assertThrows(PersistenceFailure.class, operation);
        assertSame(cause, failure.getCause());
        assertEquals("Database operation failed", failure.getMessage());
    }

    private static MongoCollection<Document> failingReads(MongoException cause) {
        var rows = driverProxy(FindIterable.class, (proxy, method) -> switch (method) {
            case "projection", "sort", "map" -> proxy;
            case "first", "into" -> throw cause;
            default -> throw new AssertionError(method);
        });
        return collection((proxy, method) -> {
            if (method.equals("find")) {
                return rows;
            }
            throw new AssertionError(method);
        });
    }

    private static MongoDatabase database(MongoCollection<Document> collection, MongoException cause) {
        return driverProxy(MongoDatabase.class, (proxy, method) -> switch (method) {
            case "getCollection" -> collection;
            case "runCommand" -> throw cause;
            default -> throw new AssertionError(method);
        });
    }

    @SuppressWarnings("unchecked")
    private static MongoCollection<Document> collection(DriverCall call) {
        return driverProxy(MongoCollection.class, call);
    }

    private static <T> T driverProxy(Class<T> type, DriverCall call) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> call.invoke(proxy, method.getName())));
    }

    @FunctionalInterface
    private interface DriverCall {
        Object invoke(Object proxy, String method);
    }
}
