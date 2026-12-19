package io.fieldservice.api.auth.adapter.out.mongo;

import com.mongodb.client.MongoCollection;
import io.fieldservice.api.auth.application.port.out.AccountReadRepository;
import io.fieldservice.api.auth.domain.Account;
import io.fieldservice.api.auth.domain.AccountRole;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.Optional;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Projections.include;
import static io.fieldservice.api.auth.domain.AccountRole.Known.MANAGER;
import static io.fieldservice.api.auth.domain.AccountRole.Known.TECHNICIAN;
import static io.fieldservice.api.shared.adapter.mongo.MongoAccess.call;

public final class MongoAccountReadRepository implements AccountReadRepository {
    private final MongoCollection<Document> users;

    public MongoAccountReadRepository(MongoCollection<Document> users) {
        this.users = users;
    }

    @Override
    public Optional<Credentials> findByEmail(String normalizedEmail) {
        return call(() -> {
            Document user = users.find(eq("email", normalizedEmail)).first();
            return Optional.ofNullable(user)
                    .map(document -> new Credentials(account(document), document.getString("passwordHash")));
        });
    }

    @Override
    public Optional<Account> findById(String id) {
        if (id == null || !ObjectId.isValid(id)) {
            return Optional.empty();
        }
        return call(() -> {
            Document user = users.find(eq("_id", new ObjectId(id)))
                    .projection(include("displayName", "role", "companyId")).first();
            return Optional.ofNullable(user).map(MongoAccountReadRepository::account);
        });
    }

    private static Account account(Document user) {
        ObjectId companyId = user.getObjectId("companyId");
        return new Account(user.getObjectId("_id").toHexString(), user.getString("displayName"),
                role(user.getString("role")), companyId == null ? null : companyId.toHexString());
    }

    private static AccountRole role(String value) {
        if (value == null || TECHNICIAN.value().equals(value)) {
            return TECHNICIAN;
        }
        return MANAGER.value().equals(value) ? MANAGER : new AccountRole.Unrecognized(value);
    }
}
