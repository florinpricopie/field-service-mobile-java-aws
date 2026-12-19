package io.fieldservice.api.workorders.application.complete;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.shared.PersistenceFailure;
import io.fieldservice.api.shared.StorageFailure;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import io.fieldservice.api.workorders.application.port.out.StubWorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.contract.ReportPhotoLinkFailure;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import io.fieldservice.api.workorders.contract.request.CompleteWorkOrderRequest;
import io.fieldservice.api.workorders.domain.DispatchOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.INVALID_INPUT;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.COMPLETED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.IN_PROGRESS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CompleteWorkOrderCommandTest {
    private static final String ORDER_ID = "order-id";
    private static final String WRENCH = "\ud83d\udd27";
    private static final Instant COMPLETED_AT = Instant.parse("2026-01-01T10:00:00Z");
    private static final TechnicianIdentity TECHNICIAN = new TechnicianIdentity("tech-id");
    private static final CompleteWorkOrderRequest REPORT = new CompleteWorkOrderRequest(ORDER_ID, "Replaced valve", new byte[] {1, 2, 3});

    private final List<String> calls = new ArrayList<>();
    private final TestOrders orders = new TestOrders(calls);
    private final TestStorage storage = new TestStorage();
    private final CompleteWorkOrderCommand command = new CompleteWorkOrderCommand(orders, orders, storage);

    @Test
    void invalidNotesFailBeforeLookingUpTheOrderOrInitializingStorage() {
        orders.status = COMPLETED;
        for (String note : new String[] {null, "", " \t\u00a0\u2003\ufeff\n", "x".repeat(1_001), WRENCH.repeat(1_001)}) {
            assertInvalidNote(new CompleteWorkOrderRequest(ORDER_ID, note, REPORT.photo()));
        }
        assertInvalidNote(null);
        assertInvalidNote(new CompleteWorkOrderRequest(ORDER_ID, " ", null));
    }

    @Test
    void aMissingOrEmptyPhotoFailsBeforeLookingUpTheOrderOrInitializingStorage() {
        for (byte[] photo : new byte[][] {null, new byte[0]}) {
            var input = new CompleteWorkOrderRequest(ORDER_ID, REPORT.note(), photo);
            var failure = assertThrows(WorkOrderFailure.class, () -> command.execute(TECHNICIAN, input));
            assertEquals(INVALID_INPUT, failure.kind());
            assertEquals("The report photo is required", failure.getMessage());
            assertTrue(calls.isEmpty());
        }
    }

    @Test
    void aNoteWithExactlyOneThousandUnicodeCodePointsIsTrimmedBeforeTheWrite() {
        String note = WRENCH.repeat(1_000);
        orders.writeSucceeds = true;

        var input = new CompleteWorkOrderRequest(ORDER_ID, "\ufeff\u2003" + note + "\u00a0\n", REPORT.photo());
        var result = command.execute(TECHNICIAN, input);

        assertEquals(ORDER_ID, result.summary().id());
        assertEquals("completed", result.summary().status());
        assertEquals(COMPLETED_AT, result.report().completedAt());
        assertEquals(note, result.report().note());
        assertEquals("https://photos.example.test/" + orders.writtenKey, result.report().photoUrl());
        assertEquals(note, orders.writtenNote);
        assertEquals(storage.uploadedKey, orders.writtenKey);
        assertEquals(List.of("check status", "upload", "write report", "sign"), calls);
    }

    @Test
    void aSigningFailureAfterTheWriteKeepsTheUploadedPhoto() {
        orders.writeSucceeds = true;
        storage.signingFailure = new IllegalStateException("Signing configuration unavailable");

        var failure = assertThrows(ReportPhotoLinkFailure.class, this::complete);

        assertSame(storage.signingFailure, failure.getCause());
        assertEquals(List.of("check status", "upload", "write report", "sign"), calls);
        assertEquals(storage.uploadedKey, orders.writtenKey);
        assertNull(storage.deletedKey);
    }

    @Test
    void aCompletedOrderReturnsConflictBeforeInitializingStorage() {
        orders.status = COMPLETED;

        var failure = assertThrows(WorkOrderFailure.class, this::complete);
        assertEquals(STATE_CONFLICT, failure.kind());
        assertEquals("Work order cannot be completed", failure.getMessage());
        assertEquals(List.of("check status"), calls);
    }

    @Test
    void aRetryKeepsTheOriginalNoteAndPhoto() {
        orders.writeSucceeds = true;
        command.execute(TECHNICIAN, REPORT);
        String originalKey = storage.uploadedKey;
        calls.clear();

        var retry = new CompleteWorkOrderRequest(ORDER_ID, "Replacement note", REPORT.photo());
        var failure = assertThrows(WorkOrderFailure.class, () -> command.execute(TECHNICIAN, retry));

        assertEquals(STATE_CONFLICT, failure.kind());
        assertEquals(List.of("check status"), calls);
        assertEquals(REPORT.note(), orders.writtenNote);
        assertEquals(originalKey, orders.writtenKey);
        assertEquals(originalKey, storage.uploadedKey);
        assertNull(storage.deletedKey);
    }

    @Test
    void anOutOfScopeOrderReturnsNotFoundBeforeInitializingStorage() {
        orders.status = null;

        var failure = assertThrows(WorkOrderFailure.class, this::complete);
        assertEquals(NOT_FOUND, failure.kind());
        assertEquals("Work order not found", failure.getMessage());
        assertEquals(List.of("check status"), calls);
    }

    @Test
    void aFailedUploadStopsBeforeTheConditionalWrite() {
        var failure = new StorageFailure(new IllegalStateException("Upload failed"));
        storage.uploadFailure = failure;

        assertSame(failure, assertThrows(StorageFailure.class, this::complete));
        assertEquals(List.of("check status", "upload"), calls);
    }

    @Test
    void anUncertainWriteLeavesTheUploadedPhotoInStorage() {
        var failure = new PersistenceFailure(new IllegalStateException("Write outcome unknown"));
        orders.writeFailure = failure;

        assertSame(failure, assertThrows(PersistenceFailure.class, this::complete));
        assertEquals(List.of("check status", "upload", "write report"), calls);
        assertEquals(REPORT.note(), orders.writtenNote);
        assertEquals(storage.uploadedKey, orders.writtenKey);
        assertNull(storage.deletedKey);
    }

    @Test
    void aConfirmedMissDeletesOnlyTheAttemptPhotoBeforeClassifyingTheConflict() {
        var failure = assertThrows(WorkOrderFailure.class, this::complete);

        assertEquals(STATE_CONFLICT, failure.kind());
        assertEquals("Work order cannot be completed", failure.getMessage());
        assertEquals(List.of("check status", "upload", "write report", "delete", "check visibility"), calls);
        assertEquals(REPORT.note(), orders.writtenNote);
        assertTrue(storage.uploadedKey.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.jpg"));
        assertEquals(storage.uploadedKey, orders.writtenKey);
        assertEquals(storage.uploadedKey, storage.deletedKey);
    }

    @Test
    void aConfirmedMissDeletesTheAttemptPhotoBeforeReturningNotFoundForAnOutOfScopeOrder() {
        orders.visible = false;

        var failure = assertThrows(WorkOrderFailure.class, this::complete);

        assertEquals(NOT_FOUND, failure.kind());
        assertEquals("Work order not found", failure.getMessage());
        assertEquals(List.of("check status", "upload", "write report", "delete", "check visibility"), calls);
        assertEquals(REPORT.note(), orders.writtenNote);
        assertEquals(storage.uploadedKey, storage.deletedKey);
    }

    private void complete() {
        command.execute(TECHNICIAN, REPORT);
    }

    private void assertInvalidNote(CompleteWorkOrderRequest input) {
        var failure = assertThrows(WorkOrderFailure.class, () -> command.execute(TECHNICIAN, input));
        assertEquals(INVALID_INPUT, failure.kind());
        assertEquals("The note must contain 1 to 1,000 characters", failure.getMessage());
        assertTrue(calls.isEmpty());
    }

    private static void assertScope(String orderId, String technicianId) {
        assertEquals(ORDER_ID, orderId);
        assertEquals(TECHNICIAN.id(), technicianId);
    }

    private final class TestStorage implements PhotoStorage {
        private StorageFailure uploadFailure;
        private IllegalStateException signingFailure;
        private String uploadedKey;
        private String deletedKey;

        @Override
        public void put(String key, byte[] jpeg, String contentType) {
            calls.add("upload");
            assertEquals("image/jpeg", contentType);
            assertArrayEquals(REPORT.photo(), jpeg);
            if (uploadFailure != null) {
                throw uploadFailure;
            }
            uploadedKey = key;
        }

        @Override
        public void delete(String key) {
            calls.add("delete");
            deletedKey = key;
        }

        @Override
        public String presignRead(String key) {
            calls.add("sign");
            assertEquals(orders.writtenKey, key);
            if (signingFailure != null) {
                throw signingFailure;
            }
            return "https://photos.example.test/" + key;
        }
    }

    private static final class TestOrders extends StubWorkOrderReadRepository implements WorkOrderWriteRepository {
        private final List<String> calls;
        private WorkOrderStatus status = IN_PROGRESS;
        private RuntimeException writeFailure;
        private boolean writeSucceeds;
        private String writtenKey;
        private String writtenNote;
        private boolean visible = true;

        private TestOrders(List<String> calls) {
            this.calls = calls;
        }

        @Override
        public Optional<WorkOrderStatus> technicianOrderStatus(String id, String technicianId) {
            calls.add("check status");
            assertScope(id, technicianId);
            return Optional.ofNullable(status);
        }

        @Override
        public Optional<WorkOrderState> complete(String id, String technicianId, String note, String key) {
            calls.add("write report");
            assertScope(id, technicianId);
            writtenKey = key;
            writtenNote = note;
            if (writeFailure != null) {
                throw writeFailure;
            }
            if (!writeSucceeds) {
                return Optional.empty();
            }
            status = COMPLETED;
            return Optional.of(new WorkOrderState(new WorkOrderHeader(id, "Repair", status, null, null),
                    null, null, null, List.of(), new WorkOrderState.SavedReport(note, COMPLETED_AT, key)));
        }

        @Override
        public Optional<DispatchOrder> claim(String id, String managerId, String companyId) {
            throw new AssertionError("Completion must not claim work");
        }

        @Override
        public Optional<DispatchOrder> assign(String id, String managerId, String companyId, String technicianId) {
            throw new AssertionError("Completion must not assign work");
        }

        @Override
        public Optional<WorkOrderState> start(String id, String technicianId) {
            throw new AssertionError("Completion must not start work");
        }

        @Override
        public boolean technicianOrderExists(String id, String technicianId) {
            calls.add("check visibility");
            assertScope(id, technicianId);
            return visible;
        }
    }
}
