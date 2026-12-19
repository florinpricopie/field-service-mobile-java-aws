package io.fieldservice.api.workorders.adapter.out.mongo;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.domain.IncomingWorkOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;
import org.bson.Document;
import org.bson.conversions.Bson;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;
import static io.fieldservice.api.shared.adapter.mongo.MongoAccess.call;
import static io.fieldservice.api.shared.adapter.mongo.MongoAccess.collection;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.SCHEDULE_ORDER;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.SUMMARY;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.companyOrder;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.AVAILABLE_REQUEST;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.INCOMING_REQUEST;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.byId;
import static io.fieldservice.api.workorders.adapter.out.mongo.WorkOrderFilters.visibleOrder;

public final class MongoWorkOrderReadRepository implements WorkOrderReadRepository {
    private final MongoCollection<Document> orders;

    public MongoWorkOrderReadRepository(MongoDatabase database) {
        orders = collection(database, "workOrders");
    }

    @Override
    public List<IncomingWorkOrder> inbox() {
        return call(() -> orders.find(AVAILABLE_REQUEST).sort(ascending("receivedAt", "_id"))
                .projection(WorkOrderDocuments.INBOX).map(WorkOrderDocuments::incomingOrder).into(new ArrayList<>()));
    }

    @Override
    public boolean incomingRequestExists(String id) {
        return call(() -> exists(and(byId(id), INCOMING_REQUEST)));
    }

    @Override
    public boolean companyOrderExists(String id, String companyId) {
        return call(() -> exists(and(byId(id), companyOrder(companyId))));
    }

    @Override
    public List<WorkOrderHeader> technicianOrders(String technicianId) {
        return call(() -> orders.find(WorkOrderFilters.technicianOrders(technicianId))
                .sort(SCHEDULE_ORDER).projection(SUMMARY).map(WorkOrderDocuments::header).into(new ArrayList<>()));
    }

    @Override
    public Optional<WorkOrderState> technicianOrder(String id, String technicianId) {
        return call(() -> {
            Document order = orders.find(visibleOrder(id, technicianId))
                    .projection(WorkOrderDocuments.TECHNICIAN_STATE).first();
            return Optional.ofNullable(order).map(WorkOrderDocuments::technicianState);
        });
    }

    @Override
    public boolean technicianOrderExists(String id, String technicianId) {
        return call(() -> exists(visibleOrder(id, technicianId)));
    }

    @Override
    public Optional<WorkOrderStatus> technicianOrderStatus(String id, String technicianId) {
        return call(() -> {
            Document order = orders.find(visibleOrder(id, technicianId)).projection(include("status")).first();
            return Optional.ofNullable(order).map(WorkOrderDocuments::currentStatus);
        });
    }

    private boolean exists(Bson filter) {
        return orders.find(filter).projection(include("_id")).first() != null;
    }
}
