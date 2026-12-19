package io.fieldservice.api.integration;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.workorders.application.complete.CompleteWorkOrderCommand;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import io.fieldservice.api.workorders.application.query.StateWorkOrderQuery;
import io.fieldservice.api.workorders.contract.ReportPhotoLinkFailure;
import io.fieldservice.api.workorders.contract.dto.WorkOrderHistoryEntry;
import io.fieldservice.api.workorders.contract.request.CompleteWorkOrderRequest;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Updates.set;
import static io.fieldservice.api.workorders.application.port.out.StubPhotoStorage.UNUSED;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.INVALID_INPUT;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ReportOperationsIT extends MongoFixture {
    @Test
    void competingCompletionsSaveOneReportSignItsPhotoAndDeleteOnlyTheLosingUpload() throws Exception {
        var technician = new ObjectId();
        var manager = new ObjectId();
        var id = new ObjectId();
        var owner = new TechnicianIdentity(technician.toHexString());
        var outsider = new TechnicianIdentity(new ObjectId().toHexString());
        var startedAt = SCHEDULED_AT.plusSeconds(5);
        var assigned = historyEntry("assigned", SCHEDULED_AT, manager);
        var started = historyEntry("in_progress", startedAt, technician);
        orders.insertOne(order(id, "in_progress", SCHEDULED_AT, new ObjectId(), technician)
                .append("startedAt", Date.from(startedAt)).append("history", List.of(assigned, started)));

        var uploads = new CyclicBarrier(2);
        var storage = new RecordingStorage(() -> awaitBothUploads(uploads), photoStorage()::presignRead);
        var complete = new CompleteWorkOrderCommand(reads, writes, storage);
        var first = new CompleteWorkOrderRequest(id.toHexString(), "  First report  ", new byte[] {1, 2});
        var second = new CompleteWorkOrderRequest(id.toHexString(), " Second report ", new byte[] {3, 4});
        var completed = oneWinner(() -> complete.execute(owner, first), () -> complete.execute(owner, second),
                "Work order cannot be completed");

        var saved = stored(id);
        var report = saved.get("report", Document.class);
        String key = report.getString("photoKey");
        assertTrue(key.matches("[0-9a-f-]{36}\\.jpg"));
        assertEquals("completed", completed.summary().status());
        assertEquals("completed", saved.getString("status"));
        assertEquals(technician, saved.getObjectId("technicianId"));
        assertEquals(startedAt, completed.startedAt());
        assertEquals(Date.from(startedAt), saved.getDate("startedAt"));
        String note = completed.report().note();
        assertTrue(Set.of("First report", "Second report").contains(note));
        var expectedPhoto = "First report".equals(note) ? first.photo() : second.photo();
        var losingPhoto = "First report".equals(note) ? second.photo() : first.photo();
        var completedAt = completed.report().completedAt();
        assertEquals(new Document("note", note).append("photoKey", key).append("completedAt", Date.from(completedAt)), report);
        assertEquals(List.of(assigned, started, historyEntry("completed", completedAt, technician)),
                saved.getList("history", Document.class));
        assertEquals(List.of("assigned", "in_progress", "completed"),
                completed.history().stream().map(WorkOrderHistoryEntry::status).toList());
        assertEquals(List.of(manager.toHexString(), owner.id(), owner.id()),
                completed.history().stream().map(WorkOrderHistoryEntry::actorId).toList());
        assertEquals(startedAt, completed.history().get(1).at());
        assertEquals(completedAt, completed.history().get(2).at());

        assertEquals(2, storage.uploaded.size());
        assertEquals(1, storage.deleted.size());
        String losingKey = storage.deleted.iterator().next();
        assertArrayEquals(losingPhoto, storage.uploaded.get(losingKey));
        assertEquals(Set.of(key), storage.objects.keySet());
        assertArrayEquals(expectedPhoto, storage.objects.get(key));

        var state = new StateWorkOrderQuery(reads, storage);
        assertFailure(NOT_FOUND, "Work order not found", () -> state.execute(outsider, id.toHexString()));
        var detail = state.execute(owner, id.toHexString());
        assertEquals(completed.summary(), detail.summary());
        assertEquals(completed.history(), detail.history());
        assertEquals(completed.report().note(), detail.report().note());
        assertEquals(completed.report().completedAt(), detail.report().completedAt());
        assertSignedPhoto(completed.report().photoUrl(), key);
        assertSignedPhoto(detail.report().photoUrl(), key);
    }

    private static void assertSignedPhoto(String url, String key) {
        var signed = URI.create(url);
        assertEquals("https", signed.getScheme());
        assertEquals("photos.example.test", signed.getHost());
        assertEquals("/reports-fixture/" + key, signed.getPath());
        var parameters = List.of(signed.getRawQuery().split("&"));
        assertTrue(parameters.contains("X-Amz-Expires=300"));
        assertTrue(parameters.stream().anyMatch(parameter -> parameter.matches("X-Amz-Signature=[0-9a-f]{64}")));
    }

    @Test
    void prematureInvalidAndOutOfScopeReportsLeaveMongoAndStorageUntouched() {
        var company = new ObjectId();
        var technician = new ObjectId();
        var owner = new TechnicianIdentity(technician.toHexString());
        var outsider = new TechnicianIdentity(new ObjectId().toHexString());
        var assigned = order(new ObjectId(), "assigned", SCHEDULED_AT, company, technician);
        var inProgress = order(new ObjectId(), "in_progress", SCHEDULED_AT, company, technician);
        orders.insertMany(List.of(assigned, inProgress));
        var complete = new CompleteWorkOrderCommand(reads, writes, UNUSED);

        assertFailure(STATE_CONFLICT, "Work order cannot be completed",
                () -> complete.execute(owner, new CompleteWorkOrderRequest(orderId(assigned), "Too early", new byte[] {1})));
        assertFailure(NOT_FOUND, "Work order not found",
                () -> complete.execute(outsider, new CompleteWorkOrderRequest(orderId(inProgress), "Outside scope", new byte[] {1})));
        assertFailure(INVALID_INPUT, "The note must contain 1 to 1,000 characters",
                () -> complete.execute(owner, new CompleteWorkOrderRequest(orderId(inProgress), "  ", new byte[] {1})));
        assertFailure(INVALID_INPUT, "The report photo is required",
                () -> complete.execute(owner, new CompleteWorkOrderRequest(orderId(inProgress), "Done", new byte[0])));
        assertNull(new StateWorkOrderQuery(reads, UNUSED).execute(owner, orderId(assigned)).report());
        assertEquals(assigned, stored(assigned.getObjectId("_id")));
        assertEquals(inProgress, stored(inProgress.getObjectId("_id")));
    }

    @Test
    void anOwnershipChangeDuringUploadRejectsTheWriteAndRemovesTheOrphan() {
        var technician = new ObjectId();
        var replacement = new ObjectId();
        var id = new ObjectId();
        var initial = order(id, "in_progress", SCHEDULED_AT, new ObjectId(), technician);
        orders.insertOne(initial);
        var storage = new RecordingStorage(() -> assertEquals(1,
                orders.updateOne(eq("_id", id), set("technicianId", replacement)).getModifiedCount()), UNUSED::presignRead);
        var complete = new CompleteWorkOrderCommand(reads, writes, storage);

        assertFailure(NOT_FOUND, "Work order not found", () -> complete.execute(new TechnicianIdentity(technician.toHexString()),
                new CompleteWorkOrderRequest(id.toHexString(), "Done", new byte[] {1})));
        assertEquals(new Document(initial).append("technicianId", replacement), stored(id));
        assertEquals(1, storage.uploaded.size());
        assertEquals(storage.uploaded.keySet(), storage.deleted);
        assertTrue(storage.objects.isEmpty());
    }

    @Test
    void failedSigningLeavesTheCommittedReportAndPhotoAvailableForAStateRead() {
        var technician = new ObjectId();
        var id = new ObjectId();
        var owner = new TechnicianIdentity(technician.toHexString());
        orders.insertOne(order(id, "in_progress", SCHEDULED_AT, new ObjectId(), technician));
        var storage = new RecordingStorage(() -> {}, key -> {
            throw new IllegalStateException("Signing configuration unavailable");
        });
        var complete = new CompleteWorkOrderCommand(reads, writes, storage);

        assertThrows(ReportPhotoLinkFailure.class, () -> complete.execute(owner,
                new CompleteWorkOrderRequest(id.toHexString(), "Done", new byte[] {1})));

        var saved = stored(id);
        String key = saved.get("report", Document.class).getString("photoKey");
        assertEquals("completed", saved.getString("status"));
        assertTrue(storage.deleted.isEmpty());
        assertEquals(Set.of(key), storage.objects.keySet());
        assertSignedPhoto(new StateWorkOrderQuery(reads, photoStorage())
                .execute(owner, id.toHexString()).report().photoUrl(), key);
    }

    private static void awaitBothUploads(CyclicBarrier uploads) {
        try {
            uploads.await(10, SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for both uploads", exception);
        } catch (BrokenBarrierException | TimeoutException exception) {
            throw new AssertionError("Both completions must upload before attempting the write", exception);
        }
    }

    private static final class RecordingStorage implements PhotoStorage {
        private final Runnable afterUpload;
        private final Function<String, String> sign;
        private final ConcurrentHashMap<String, byte[]> uploaded = new ConcurrentHashMap<>();
        private final ConcurrentHashMap<String, byte[]> objects = new ConcurrentHashMap<>();
        private final Set<String> deleted = ConcurrentHashMap.newKeySet();

        private RecordingStorage(Runnable afterUpload, Function<String, String> sign) {
            this.afterUpload = afterUpload;
            this.sign = sign;
        }

        @Override
        public void put(String key, byte[] photo, String contentType) {
            byte[] copy = photo.clone();
            assertNull(uploaded.putIfAbsent(key, copy));
            objects.put(key, copy);
            afterUpload.run();
        }

        @Override
        public void delete(String key) {
            assertNotNull(objects.remove(key));
            assertTrue(deleted.add(key));
        }

        @Override
        public String presignRead(String key) {
            return sign.apply(key);
        }
    }
}
