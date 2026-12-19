package io.fieldservice.api.workorders.application.port.out;

import io.fieldservice.api.workorders.domain.IncomingWorkOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;

import java.util.List;
import java.util.Optional;

public interface WorkOrderReadRepository {
    List<IncomingWorkOrder> inbox();

    boolean incomingRequestExists(String id);

    boolean companyOrderExists(String id, String companyId);

    List<WorkOrderHeader> technicianOrders(String technicianId);

    Optional<WorkOrderState> technicianOrder(String id, String technicianId);

    boolean technicianOrderExists(String id, String technicianId);

    Optional<WorkOrderStatus> technicianOrderStatus(String id, String technicianId);
}
