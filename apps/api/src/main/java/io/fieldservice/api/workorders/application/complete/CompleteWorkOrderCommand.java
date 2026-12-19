package io.fieldservice.api.workorders.application.complete;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.shared.StorageFailure;
import io.fieldservice.api.workorders.application.WorkOrderResultMapper;
import io.fieldservice.api.workorders.application.port.in.CompleteWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.out.PhotoStorage;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.contract.ReportPhotoLinkFailure;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;
import io.fieldservice.api.workorders.contract.request.CompleteWorkOrderRequest;

import java.util.UUID;

public final class CompleteWorkOrderCommand implements CompleteWorkOrderUseCase {
    private final WorkOrderReadRepository reads;
    private final WorkOrderWriteRepository writes;
    private final PhotoStorage storage;
    private final ReportCompletionRules rules = new ReportCompletionRules();

    public CompleteWorkOrderCommand(WorkOrderReadRepository reads, WorkOrderWriteRepository writes,
                                    PhotoStorage storage) {
        this.reads = reads;
        this.writes = writes;
        this.storage = storage;
    }

    @Override
    public String validateAndTrimNote(String note) {
        return rules.validateAndTrim(note);
    }

    @Override
    public TechnicianDetail execute(TechnicianIdentity technician, CompleteWorkOrderRequest input) {
        String note = validateAndTrimNote(input == null ? null : input.note());
        String orderId = input.orderId();
        byte[] photo = input.photo();
        rules.requirePhoto(photo);
        String technicianId = technician.id();
        var current = reads.technicianOrderStatus(orderId, technicianId)
                .orElseThrow(rules::workOrderNotFound);
        rules.requireInProgress(current);

        String key = UUID.randomUUID() + ".jpg";
        storage.put(key, photo, "image/jpeg");

        var updated = writes.complete(orderId, technicianId, note, key);
        if (updated.isEmpty()) {
            // A write exception can follow a committed update. Delete only after a confirmed miss.
            storage.delete(key);
            throw rules.completionMiss(reads.technicianOrderExists(orderId, technicianId));
        }

        var completed = updated.get();
        try {
            return WorkOrderResultMapper.technicianDetail(completed, storage.presignRead(completed.report().photoKey()));
        } catch (StorageFailure | IllegalStateException failure) {
            throw new ReportPhotoLinkFailure(failure);
        }
    }
}
