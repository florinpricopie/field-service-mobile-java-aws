package io.fieldservice.api.workorders.application.query;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.shared.StorageFailure;
import io.fieldservice.api.workorders.application.WorkOrderResultMapper;
import io.fieldservice.api.workorders.application.port.in.GetWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.out.PhotoLinkSigner;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.contract.ReportPhotoLinkFailure;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.COMPLETED;

public final class StateWorkOrderQuery implements GetWorkOrderUseCase {
    private final WorkOrderReadRepository reads;
    private final PhotoLinkSigner storage;

    public StateWorkOrderQuery(WorkOrderReadRepository reads, PhotoLinkSigner storage) {
        this.reads = reads;
        this.storage = storage;
    }

    @Override
    public TechnicianDetail execute(TechnicianIdentity technician, String orderId) {
        var stored = reads.technicianOrder(orderId, technician.id())
                .orElseThrow(() -> new WorkOrderFailure(NOT_FOUND, "Work order not found"));
        var report = stored.report();
        String key = report == null ? null : report.photoKey();
        if (stored.header().status() != COMPLETED || key == null || key.isBlank()) {
            return WorkOrderResultMapper.technicianDetail(stored, null);
        }
        try {
            return WorkOrderResultMapper.technicianDetail(stored, storage.presignRead(key));
        } catch (StorageFailure | IllegalStateException failure) {
            throw new ReportPhotoLinkFailure(failure);
        }
    }
}
