package io.fieldservice.api.http.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.fieldservice.api.company.contract.dto.CompanyDetail;
import io.fieldservice.api.workorders.contract.dto.DispatchResult;
import io.fieldservice.api.company.contract.dto.CompanyWork;
import io.fieldservice.api.workorders.contract.dto.IncomingRequest;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;
import io.fieldservice.api.workorders.contract.dto.WorkOrderList;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.List;
import java.util.Map;

public final class WorkOrderResponses {
    private static final DateTimeFormatter DATE_FORMAT = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();

    private WorkOrderResponses() {}

    private static List<Summary> summaries(List<WorkOrderSummary> orders) {
        return orders.stream().map(WorkOrderResponses::summary).toList();
    }

    public static TechnicianDetailResponse technicianDetail(TechnicianDetail detail) {
        var history = detail.history().stream()
                .map(entry -> new HistoryEntry(entry.status(), isoDate(entry.at()), entry.actorId())).toList();
        var report = detail.report() == null ? null : new Report(detail.report().note(),
                isoDate(detail.report().completedAt()), detail.report().photoUrl());
        return new TechnicianDetailResponse(summary(detail.summary()), detail.address(), detail.description(),
                isoDate(detail.startedAt()), history, report);
    }

    private static Summary summary(WorkOrderSummary order) {
        return new Summary(order.id(), order.title(), order.status(),
                isoDate(order.scheduledStartAt()), isoDate(order.scheduledEndAt()));
    }

    private static String isoDate(Instant date) {
        return date == null ? null : DATE_FORMAT.format(date);
    }

    public record Summary(String id, String title, String status, String scheduledStartAt, String scheduledEndAt) {}

    public record TechnicianDetailResponse(@JsonUnwrapped Summary summary, String address, String description,
                                           String startedAt, List<HistoryEntry> history, Report report) {}

    public record HistoryEntry(String status, String at, String actorId) {}

    public record Report(String note, String completedAt, String photoUrl) {}

    public static Map<String, ?> list(WorkOrderList orders) {
        return switch (orders) {
            case WorkOrderList.Inbox inbox -> Map.of("requests",
                    inbox.requests().stream().map(WorkOrderResponses::incomingRequest).toList());
            case WorkOrderList.Assigned assigned -> Map.of("workOrders", summaries(assigned.workOrders()));
        };
    }

    private static IncomingRequestResponse incomingRequest(IncomingRequest request) {
        return new IncomingRequestResponse(request.id(), request.title(), isoDate(request.receivedAt()),
                isoDate(request.scheduledStartAt()), isoDate(request.scheduledEndAt()));
    }

    public static CompanyWorkResponse companyWork(CompanyWork work) {
        return new CompanyWorkResponse(work.companyName(), summaries(work.workOrders()));
    }

    public static CompanyDetailResponse companyDetail(CompanyDetail detail) {
        return new CompanyDetailResponse(summary(detail.summary()), detail.address(), detail.description(),
                isoDate(detail.claimedAt()), detail.technician(), detail.eligibleTechnicians());
    }

    public static CompanyDetailResponse dispatchResult(DispatchResult result) {
        return new CompanyDetailResponse(summary(result.summary()), result.address(), result.description(),
                isoDate(result.claimedAt()), result.technician(), null);
    }

    public record IncomingRequestResponse(String id, String title, String receivedAt, String scheduledStartAt,
                                          String scheduledEndAt) {}

    public record CompanyWorkResponse(String companyName, List<Summary> workOrders) {}

    public record CompanyDetailResponse(@JsonUnwrapped Summary summary, String address, String description,
                                        String claimedAt, Technician technician,
                                        @JsonInclude(JsonInclude.Include.NON_NULL) List<Technician> eligibleTechnicians) {}
}
