package io.fieldservice.api.workorders.application.query;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.workorders.application.port.out.StubWorkOrderReadRepository;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static io.fieldservice.api.workorders.application.port.out.StubPhotoStorage.UNUSED;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.ASSIGNED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.COMPLETED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class StateWorkOrderQueryTest {
    private static final String ORDER_ID = "order-id";
    private static final TechnicianIdentity OWNER = new TechnicianIdentity("tech-id");
    private final List<String> calls = new ArrayList<>();

    @Test
    void signsTheStoredKeyAfterOneScopedReadAndRenewsOnTheNextRequest() {
        var savedReport = new WorkOrderState.SavedReport("Checked", null, "completed.jpg");
        var query = new StateWorkOrderQuery(reader(COMPLETED, savedReport), key -> {
            calls.add("sign");
            assertEquals("completed.jpg", key);
            return "https://photos.example.test/signed/" + calls.size();
        });

        assertEquals("https://photos.example.test/signed/2", query.execute(OWNER, ORDER_ID).report().photoUrl());
        assertEquals("https://photos.example.test/signed/4", query.execute(OWNER, ORDER_ID).report().photoUrl());
        assertEquals(List.of("lookup", "sign", "lookup", "sign"), calls);
    }

    @Test
    void absentOrBlankKeysAndNonCompletedStatusNeverInitializeSigning() {
        for (String key : new String[] {null, " "}) {
            var query = new StateWorkOrderQuery(reader(COMPLETED, new WorkOrderState.SavedReport("Checked", null, key)), UNUSED);
            assertNull(query.execute(OWNER, ORDER_ID).report().photoUrl());
        }
        var assigned = new StateWorkOrderQuery(
                reader(ASSIGNED, new WorkOrderState.SavedReport("Checked", null, "private.jpg")), UNUSED);
        assertNull(assigned.execute(OWNER, ORDER_ID).report().photoUrl());
        var withoutReport = new StateWorkOrderQuery(reader(COMPLETED, null), UNUSED);
        assertNull(withoutReport.execute(OWNER, ORDER_ID).report());
        assertEquals(List.of("lookup", "lookup", "lookup", "lookup"), calls);
    }

    @Test
    void outOfScopeOrdersNeverInitializeSigning() {
        var query = new StateWorkOrderQuery(reader(null, null), UNUSED);
        var failure = assertThrows(WorkOrderFailure.class, () -> query.execute(OWNER, ORDER_ID));
        assertEquals(NOT_FOUND, failure.kind());
        assertEquals("Work order not found", failure.getMessage());
        assertEquals(List.of("lookup"), calls);
    }

    private StubWorkOrderReadRepository reader(WorkOrderStatus status, WorkOrderState.SavedReport report) {
        return new StubWorkOrderReadRepository() {
            @Override
            public Optional<WorkOrderState> technicianOrder(String orderId, String technicianId) {
                calls.add("lookup");
                assertEquals(ORDER_ID, orderId);
                assertEquals(OWNER.id(), technicianId);
                if (status == null) {
                    return Optional.empty();
                }
                return Optional.of(new WorkOrderState(new WorkOrderHeader(orderId, "Repair", status, null, null),
                        null, null, null, List.of(), report));
            }
        };
    }
}
