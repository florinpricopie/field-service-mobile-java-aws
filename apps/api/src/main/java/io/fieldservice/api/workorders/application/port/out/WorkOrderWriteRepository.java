package io.fieldservice.api.workorders.application.port.out;

import io.fieldservice.api.workorders.domain.DispatchOrder;
import io.fieldservice.api.workorders.domain.WorkOrderState;

import java.util.Optional;

/** An empty result is a confirmed conditional write miss. Write errors propagate to the caller. */
public interface WorkOrderWriteRepository {
    Optional<DispatchOrder> claim(String id, String managerId, String companyId);

    Optional<DispatchOrder> assign(String id, String managerId, String companyId, String technicianId);

    Optional<WorkOrderState> start(String id, String technicianId);

    /** A successful write returns the completed order and its saved report. */
    Optional<WorkOrderState> complete(String id, String technicianId, String note, String photoKey);
}
