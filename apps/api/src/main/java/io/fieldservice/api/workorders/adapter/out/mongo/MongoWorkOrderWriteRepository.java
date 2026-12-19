package io.fieldservice.api.workorders.adapter.out.mongo;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.domain.DispatchOrder;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.Date;
import java.util.Optional;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.push;
import static com.mongodb.client.model.Updates.set;
import static io.fieldservice.api.shared.adapter.mongo.MongoAccess.call;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.COMPANY_DETAIL;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.ASSIGNED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.CLAIMED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.COMPLETED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.IN_PROGRESS;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderDocuments.historyEntry;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.AVAILABLE_REQUEST;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.byId;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.company;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.ownedOrder;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.status;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.visibleOrder;

public final class MongoWorkOrderWriteRepository implements WorkOrderWriteRepository {
    private final MongoCollection<Document> orders;

    public MongoWorkOrderWriteRepository(MongoCollection<Document> orders) {
        this.orders = orders;
    }

    @Override
    public Optional<DispatchOrder> claim(String id, String managerId, String companyId) {
        return call(() -> {
            Document order = orders.findOneAndUpdate(and(byId(id), AVAILABLE_REQUEST),
                    combine(set("status", CLAIMED.value()), set("companyId", new ObjectId(companyId)),
                            set("claimedBy", new ObjectId(managerId)), set("claimedAt", new Date())),
                    updatedWith(COMPANY_DETAIL));
            return Optional.ofNullable(order).map(WorkOrderDocuments::dispatchOrder);
        });
    }

    @Override
    public Optional<DispatchOrder> assign(String id, String managerId, String companyId, String technicianId) {
        return call(() -> {
            Document order = orders.findOneAndUpdate(
                    and(byId(id), company(companyId), status(CLAIMED), eq("technicianId", null)),
                    combine(set("status", ASSIGNED.value()), set("technicianId", new ObjectId(technicianId)),
                            push("history", historyEntry(ASSIGNED, new Date(), managerId))),
                    updatedWith(COMPANY_DETAIL));
            return Optional.ofNullable(order).map(WorkOrderDocuments::dispatchOrder);
        });
    }

    @Override
    public Optional<WorkOrderState> start(String id, String technicianId) {
        return call(() -> {
            Date startedAt = new Date();
            Document order = orders.findOneAndUpdate(and(ownedOrder(id, technicianId), status(ASSIGNED)),
                    combine(set("status", IN_PROGRESS.value()), set("startedAt", startedAt),
                            push("history", historyEntry(IN_PROGRESS, startedAt, technicianId))),
                    updatedWith(WorkOrderDocuments.TECHNICIAN_DETAIL));
            return Optional.ofNullable(order).map(WorkOrderDocuments::technicianState);
        });
    }

    @Override
    public Optional<WorkOrderState> complete(String id, String technicianId, String note, String photoKey) {
        return call(() -> {
            Date completedAt = new Date();
            Document report = WorkOrderDocuments.savedReport(note, photoKey, completedAt);
            Document order = orders.findOneAndUpdate(and(visibleOrder(id, technicianId), status(IN_PROGRESS)),
                    combine(set("status", COMPLETED.value()), set("report", report),
                            push("history", historyEntry(COMPLETED, completedAt, technicianId))),
                    updatedWith(WorkOrderDocuments.TECHNICIAN_STATE));
            return Optional.ofNullable(order).map(WorkOrderDocuments::technicianState);
        });
    }

    private static FindOneAndUpdateOptions updatedWith(Bson projection) {
        return new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER).projection(projection);
    }
}
