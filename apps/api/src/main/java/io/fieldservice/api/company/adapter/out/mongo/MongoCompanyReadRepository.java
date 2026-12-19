package io.fieldservice.api.company.adapter.out.mongo;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.company.application.port.out.CompanyReadRepository;
import io.fieldservice.api.company.domain.CompanyOrder;
import io.fieldservice.api.company.domain.CompanyOrderSummary;
import io.fieldservice.api.company.domain.CompanyWorkView;
import io.fieldservice.api.shared.adapter.mongo.WorkOrderFields;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.Optional;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Projections.include;
import static io.fieldservice.api.shared.adapter.mongo.MongoAccess.call;
import static io.fieldservice.api.shared.adapter.mongo.MongoAccess.collection;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.COMPANY_DETAIL;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.SCHEDULE_ORDER;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.SUMMARY;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.instant;

public final class MongoCompanyReadRepository implements CompanyReadRepository {
    private final MongoCollection<Document> companies;
    private final MongoCollection<Document> orders;

    public MongoCompanyReadRepository(MongoDatabase database) {
        companies = collection(database, "companies");
        orders = collection(database, "workOrders");
    }

    @Override
    public CompanyWorkView companyWork(String companyId) {
        return call(() -> {
            Document company = companies.find(eq("_id", new ObjectId(companyId))).projection(include("name")).first();
            var work = orders.find(WorkOrderFields.companyOrder(companyId))
                    .sort(SCHEDULE_ORDER).projection(SUMMARY).map(MongoCompanyReadRepository::summary).into(new ArrayList<>());
            return new CompanyWorkView(company == null ? null : company.getString("name"), work);
        });
    }

    @Override
    public Optional<CompanyOrder> companyOrder(String id, String companyId) {
        return call(() -> Optional.ofNullable(orders.find(and(eq("_id", new ObjectId(id)),
                        WorkOrderFields.companyOrder(companyId)))
                .projection(COMPANY_DETAIL).first()).map(MongoCompanyReadRepository::detail));
    }

    private static CompanyOrder detail(Document order) {
        var technicianId = order.getObjectId("technicianId");
        return new CompanyOrder(summary(order), order.getString("address"), order.getString("description"),
                instant(order.getDate("claimedAt")), technicianId == null ? null : technicianId.toHexString());
    }

    private static CompanyOrderSummary summary(Document order) {
        var summary = WorkOrderFields.readSummary(order);
        return new CompanyOrderSummary(summary.id(), summary.title(), summary.status(),
                summary.scheduledStartAt(), summary.scheduledEndAt());
    }
}
