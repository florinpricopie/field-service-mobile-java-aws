package io.fieldservice.api.workorders;

import org.bson.Document;
import org.bson.conversions.Bson;

import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Date;

import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;

public record WorkOrderSummary(String id, String title, String status, String scheduledStartAt, String scheduledEndAt) {
    public static final Bson FIELDS = include("title", "status", "scheduledStartAt", "scheduledEndAt");
    public static final Bson SCHEDULE_ORDER = ascending("scheduledStartAt", "_id");
    private static final DateTimeFormatter DATE_FORMAT = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();

    public static WorkOrderSummary fromDocument(Document order) {
        return new WorkOrderSummary(order.getObjectId("_id").toHexString(), order.getString("title"),
                order.getString("status"), isoDate(order.getDate("scheduledStartAt")),
                isoDate(order.getDate("scheduledEndAt")));
    }

    public static String isoDate(Date date) {
        return date == null ? null : DATE_FORMAT.format(date.toInstant());
    }
}
