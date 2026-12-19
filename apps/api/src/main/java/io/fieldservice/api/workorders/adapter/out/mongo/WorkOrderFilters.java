package io.fieldservice.api.workorders.adapter.out.mongo;

import io.fieldservice.api.workorders.domain.WorkOrderStatus;
import org.bson.BsonType;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.in;
import static com.mongodb.client.model.Filters.type;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.ASSIGNED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.AVAILABLE;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.COMPLETED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.IN_PROGRESS;

final class WorkOrderFilters {
    static final Bson INCOMING_REQUEST = type("receivedAt", BsonType.DATE_TIME);
    static final Bson AVAILABLE_REQUEST = and(status(AVAILABLE), eq("companyId", null),
            eq("technicianId", null), INCOMING_REQUEST);
    private static final Bson TECHNICIAN_STATUSES = in("status", ASSIGNED.value(), IN_PROGRESS.value(), COMPLETED.value());

    private WorkOrderFilters() {}

    static Bson byId(String id) {
        return eq("_id", new ObjectId(id));
    }

    static Bson status(WorkOrderStatus status) {
        return eq("status", status.value());
    }

    static Bson technicianOrders(String technicianId) {
        return and(eq("technicianId", new ObjectId(technicianId)), TECHNICIAN_STATUSES);
    }

    static Bson ownedOrder(String id, String technicianId) {
        return and(byId(id), eq("technicianId", new ObjectId(technicianId)));
    }

    static Bson visibleOrder(String id, String technicianId) {
        return and(ownedOrder(id, technicianId), TECHNICIAN_STATUSES);
    }
}
