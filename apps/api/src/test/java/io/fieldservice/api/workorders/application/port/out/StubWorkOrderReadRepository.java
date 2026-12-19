package io.fieldservice.api.workorders.application.port.out;

import io.fieldservice.api.workorders.domain.IncomingWorkOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;

import java.util.List;
import java.util.Optional;

public abstract class StubWorkOrderReadRepository implements WorkOrderReadRepository {
    @Override
    public List<IncomingWorkOrder> inbox() {
        throw new AssertionError("Unexpected inbox lookup");
    }

    @Override
    public boolean incomingRequestExists(String id) {
        throw new AssertionError("Unexpected incoming request lookup");
    }

    @Override
    public boolean companyOrderExists(String id, String companyId) {
        throw new AssertionError("Unexpected company order lookup");
    }

    @Override
    public List<WorkOrderHeader> technicianOrders(String technicianId) {
        throw new AssertionError("Unexpected technician list lookup");
    }

    @Override
    public Optional<WorkOrderState> technicianOrder(String id, String technicianId) {
        throw new AssertionError("Unexpected technician detail lookup");
    }

    @Override
    public boolean technicianOrderExists(String id, String technicianId) {
        throw new AssertionError("Unexpected technician order lookup");
    }

    @Override
    public Optional<WorkOrderStatus> technicianOrderStatus(String id, String technicianId) {
        throw new AssertionError("Unexpected order status lookup");
    }
}
