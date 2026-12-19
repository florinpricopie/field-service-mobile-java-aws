package io.fieldservice.api.http;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.fieldservice.api.auth.application.authorization.AuthorizationService;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository;
import io.fieldservice.api.auth.domain.Account;
import io.fieldservice.api.company.application.port.out.CompanyReadRepository;
import io.fieldservice.api.company.domain.CompanyOrder;
import io.fieldservice.api.company.domain.CompanyOrderSummary;
import io.fieldservice.api.company.domain.CompanyWorkView;
import io.fieldservice.api.http.workorders.WorkOrderHandler;
import io.fieldservice.api.shared.PersistenceFailure;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.application.query.TechnicianDirectoryQuery;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.technician.domain.TechnicianProfile;
import io.fieldservice.api.workorders.application.assign.AssignWorkOrderCommand;
import io.fieldservice.api.workorders.application.claim.ClaimWorkOrderCommand;
import io.fieldservice.api.workorders.application.complete.CompleteWorkOrderCommand;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import io.fieldservice.api.workorders.application.port.out.StubWorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.application.query.ListWorkOrdersQuery;
import io.fieldservice.api.workorders.application.query.StateWorkOrderQuery;
import io.fieldservice.api.workorders.application.start.StartWorkOrderCommand;
import io.fieldservice.api.workorders.domain.DispatchOrder;
import io.fieldservice.api.workorders.domain.IncomingWorkOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static io.fieldservice.api.workorders.application.port.out.StubPhotoStorage.UNUSED;
import static io.fieldservice.api.auth.domain.AccountRole.Known.MANAGER;
import static io.fieldservice.api.auth.domain.AccountRole.Known.TECHNICIAN;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.ASSIGNED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.CLAIMED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.COMPLETED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.IN_PROGRESS;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

abstract class HandlerInvocationFixture {
    static final String MANAGER_ID = "100000000000000000000001";
    static final String TECHNICIAN_ID = "100000000000000000000002";
    private static final String COMPANY_ID = "200000000000000000000001";
    static final String ORDER_ID = "300000000000000000000001";
    static final Instant DATE = Instant.parse("2026-01-02T03:04:05.123Z");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Account MANAGER_ACCOUNT = new Account(MANAGER_ID, "Mara", MANAGER, COMPANY_ID);
    private static final Account TECHNICIAN_ACCOUNT = new Account(TECHNICIAN_ID, "Alex", TECHNICIAN, COMPANY_ID);

    final TestOrders orders = new TestOrders();
    final CompanyReadRepository companyReads = new TestCompany();
    final TechnicianDirectory directory = new TechnicianDirectoryQuery(new TestRoster());
    final List<String> operations = new ArrayList<>();
    final List<String> logs = new ArrayList<>();
    final AccountReadRepository accounts = new TestAccounts();
    final AuthorizationService access = new AuthorizationService(accounts, token -> switch (token) {
        case "manager" -> Optional.of(MANAGER_ID);
        case "technician" -> Optional.of(TECHNICIAN_ID);
        default -> Optional.empty();
    });
    private final Context context = testContext();

    WorkOrderHandler workOrderHandler() {
        return workOrderHandler(UNUSED);
    }

    WorkOrderHandler workOrderHandler(PhotoStorage storage) {
        return new WorkOrderHandler(access, new ListWorkOrdersQuery(orders), new StateWorkOrderQuery(orders, storage),
                new ClaimWorkOrderCommand(orders, orders), new AssignWorkOrderCommand(orders, orders, directory),
                new StartWorkOrderCommand(orders, orders), new CompleteWorkOrderCommand(orders, orders, storage));
    }

    APIGatewayV2HTTPResponse invoke(RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> handler,
                                    APIGatewayV2HTTPEvent event) {
        return handler.handleRequest(event, context);
    }

    static JsonNode payload(APIGatewayV2HTTPResponse response, int status) throws IOException {
        assertEquals(status, response.getStatusCode());
        assertEquals("application/json; charset=utf-8", response.getHeaders().get("Content-Type"));
        return JSON.readTree(response.getBody());
    }

    static APIGatewayV2HTTPEvent event(String route, String token) {
        var event = new APIGatewayV2HTTPEvent();
        event.setRouteKey(route);
        var headers = new HashMap<String, String>();
        if (token != null) {
            headers.put("Authorization", "Bearer " + token);
        }
        event.setHeaders(headers);
        return event;
    }

    static APIGatewayV2HTTPEvent orderEvent(String route, String token) {
        var event = event(route, token);
        event.setPathParameters(Map.of("id", ORDER_ID));
        return event;
    }

    private Context testContext() {
        var logger = new LambdaLogger() {
            @Override
            public void log(String message) {
                logs.add(message);
            }

            @Override
            public void log(byte[] message) {
                logs.add(new String(message, UTF_8));
            }
        };
        return (Context) Proxy.newProxyInstance(Context.class.getClassLoader(), new Class<?>[] {Context.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getLogger")) {
                        return logger;
                    }
                    throw new AssertionError(method.getName());
                });
    }

    private static final class TestAccounts implements AccountReadRepository {
        @Override
        public Optional<Credentials> findByEmail(String email) {
            return switch (email) {
                case "manager@example.test" -> Optional.of(new Credentials(MANAGER_ACCOUNT, "stored"));
                case "alex@example.test" -> Optional.of(new Credentials(TECHNICIAN_ACCOUNT, "stored"));
                default -> Optional.empty();
            };
        }

        @Override
        public Optional<Account> findById(String id) {
            return switch (id) {
                case MANAGER_ID -> Optional.of(MANAGER_ACCOUNT);
                case TECHNICIAN_ID -> Optional.of(TECHNICIAN_ACCOUNT);
                default -> Optional.empty();
            };
        }
    }

    private final class TestCompany implements CompanyReadRepository {
        private final CompanyOrderSummary summary = new CompanyOrderSummary(ORDER_ID, "Repair", "assigned", DATE, null);

        @Override
        public CompanyWorkView companyWork(String companyId) {
            assertEquals(COMPANY_ID, companyId);
            operations.add("company list");
            return new CompanyWorkView("Northline", List.of(summary));
        }

        @Override
        public Optional<CompanyOrder> companyOrder(String id, String companyId) {
            assertEquals(ORDER_ID, id);
            assertEquals(COMPANY_ID, companyId);
            operations.add("company detail");
            return Optional.of(new CompanyOrder(summary, "Main Street", "Replace valve", DATE, TECHNICIAN_ID));
        }
    }

    private final class TestRoster implements TechnicianReadRepository {
        @Override
        public List<TechnicianProfile> technicians(String companyId) {
            assertEquals(COMPANY_ID, companyId);
            operations.add("roster");
            return List.of(new TechnicianProfile(TECHNICIAN_ID, "Alex"));
        }

        @Override
        public Optional<TechnicianProfile> find(String companyId, String technicianId) {
            assertEquals(TECHNICIAN_ID, technicianId);
            assertEquals(COMPANY_ID, companyId);
            operations.add("technician lookup");
            return Optional.of(new TechnicianProfile(technicianId, "Alex"));
        }
    }

    final class TestOrders extends StubWorkOrderReadRepository implements WorkOrderWriteRepository {
        WorkOrderStatus status = IN_PROGRESS;
        String photoKey;
        boolean reportSaved;
        boolean visible = true;
        PersistenceFailure writeFailure;

        @Override
        public List<IncomingWorkOrder> inbox() {
            operations.add("inbox");
            return List.of(new IncomingWorkOrder(ORDER_ID, "Repair", DATE, DATE, null));
        }

        @Override
        public Optional<DispatchOrder> claim(String id, String managerId, String companyId) {
            assertDispatchScope(id, managerId, companyId);
            operations.add("claim");
            return Optional.of(dispatchOrder(CLAIMED));
        }

        @Override
        public Optional<DispatchOrder> assign(String id, String managerId, String companyId, String technicianId) {
            assertDispatchScope(id, managerId, companyId);
            assertEquals(TECHNICIAN_ID, technicianId);
            operations.add("assign");
            return Optional.of(dispatchOrder(ASSIGNED));
        }

        @Override
        public List<WorkOrderHeader> technicianOrders(String technicianId) {
            assertEquals(TECHNICIAN_ID, technicianId);
            operations.add("technician list");
            return List.of(header(ASSIGNED));
        }

        @Override
        public Optional<WorkOrderState> technicianOrder(String id, String technicianId) {
            assertTechnicianScope(id, technicianId);
            operations.add("technician detail");
            if (!visible) {
                return Optional.empty();
            }
            var detail = reportSaved
                    ? technicianState(COMPLETED, DATE, List.of(), new WorkOrderState.SavedReport("Done", DATE, photoKey))
                    : technicianState(ASSIGNED, null, List.of(), null);
            return Optional.of(detail);
        }

        @Override
        public Optional<WorkOrderState> start(String id, String technicianId) {
            assertTechnicianScope(id, technicianId);
            operations.add("start");
            return Optional.of(technicianState(IN_PROGRESS, DATE,
                    List.of(new WorkOrderState.HistoryEntry("in_progress", DATE, technicianId)), null));
        }

        @Override
        public Optional<WorkOrderStatus> technicianOrderStatus(String id, String technicianId) {
            assertTechnicianScope(id, technicianId);
            operations.add("status");
            return Optional.of(status);
        }

        @Override
        public Optional<WorkOrderState> complete(String id, String technicianId, String note, String key) {
            assertTechnicianScope(id, technicianId);
            assertEquals("Done", note);
            assertTrue(key.endsWith(".jpg"));
            operations.add("complete");
            if (writeFailure != null) {
                throw writeFailure;
            }
            return Optional.of(technicianState(COMPLETED, DATE, List.of(), new WorkOrderState.SavedReport(note, DATE, key)));
        }

        private void assertDispatchScope(String id, String managerId, String companyId) {
            assertEquals(ORDER_ID, id);
            assertEquals(MANAGER_ID, managerId);
            assertEquals(COMPANY_ID, companyId);
        }

        private void assertTechnicianScope(String id, String technicianId) {
            assertEquals(ORDER_ID, id);
            assertEquals(TECHNICIAN_ID, technicianId);
        }

        private WorkOrderState technicianState(WorkOrderStatus status, Instant startedAt,
                                               List<WorkOrderState.HistoryEntry> history, WorkOrderState.SavedReport report) {
            return new WorkOrderState(header(status), "Main Street", "Replace valve", startedAt, history, report);
        }

        private DispatchOrder dispatchOrder(WorkOrderStatus status) {
            return new DispatchOrder(header(status), "Main Street", "Replace valve", DATE);
        }

        private WorkOrderHeader header(WorkOrderStatus status) {
            return new WorkOrderHeader(ORDER_ID, "Repair", status, DATE, null);
        }
    }
}
