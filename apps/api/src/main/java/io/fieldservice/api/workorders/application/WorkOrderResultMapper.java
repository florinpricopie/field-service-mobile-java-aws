package io.fieldservice.api.workorders.application;

import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.workorders.contract.dto.DispatchResult;
import io.fieldservice.api.workorders.contract.dto.CompletionReport;
import io.fieldservice.api.workorders.contract.dto.IncomingRequest;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;
import io.fieldservice.api.workorders.contract.dto.WorkOrderHistoryEntry;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;
import io.fieldservice.api.workorders.domain.DispatchOrder;
import io.fieldservice.api.workorders.domain.IncomingWorkOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;

public final class WorkOrderResultMapper {
    private WorkOrderResultMapper() {}

    public static TechnicianDetail technicianDetail(WorkOrderState order, String photoUrl) {
        var history = order.history().stream()
                .map(entry -> new WorkOrderHistoryEntry(entry.status(), entry.at(), entry.actorId())).toList();
        var savedReport = order.report();
        var report = savedReport == null ? null : new CompletionReport(savedReport.note(), savedReport.completedAt(), photoUrl);
        return new TechnicianDetail(summary(order.header()), order.address(), order.description(), order.startedAt(), history, report);
    }

    public static DispatchResult dispatchResult(DispatchOrder order, Technician technician) {
        return new DispatchResult(summary(order.header()), order.address(), order.description(), order.claimedAt(), technician);
    }

    public static WorkOrderSummary summary(WorkOrderHeader order) {
        return new WorkOrderSummary(order.id(), order.title(), order.status().value(),
                order.scheduledStartAt(), order.scheduledEndAt());
    }

    public static IncomingRequest incomingRequest(IncomingWorkOrder order) {
        return new IncomingRequest(order.id(), order.title(), order.receivedAt(),
                order.scheduledStartAt(), order.scheduledEndAt());
    }
}
