package io.fieldservice.api.shared.adapter.mongo;

import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.time.Instant;
import java.util.Date;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.ne;
import static com.mongodb.client.model.Projections.fields;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;

/** MongoDB fields shared by the company and work-order adapters. */
public final class WorkOrderFields {
    public static final Bson SUMMARY = include("title", "status", "scheduledStartAt", "scheduledEndAt");
    public static final Bson COMPANY_DETAIL = fields(SUMMARY, include("address", "description", "claimedAt", "technicianId"));
    public static final Bson SCHEDULE_ORDER = ascending("scheduledStartAt", "_id");

    private WorkOrderFields() {}

    public static Bson company(String companyId) {
        return eq("companyId", new ObjectId(companyId));
    }

    public static Bson companyOrder(String companyId) {
        return and(company(companyId), ne("status", "available"));
    }

    public static Summary readSummary(Document order) {
        return new Summary(order.getObjectId("_id").toHexString(), order.getString("title"), order.getString("status"),
                instant(order.getDate("scheduledStartAt")), instant(order.getDate("scheduledEndAt")));
    }

    public static Instant instant(Date date) {
        return date == null ? null : date.toInstant();
    }

    public record Summary(String id, String title, String status, Instant scheduledStartAt, Instant scheduledEndAt) {}
}
