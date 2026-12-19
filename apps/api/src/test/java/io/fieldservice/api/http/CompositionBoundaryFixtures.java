package io.fieldservice.api.http;

import com.mongodb.client.MongoCollection;
import io.fieldservice.api.auth.adapter.out.mongo.MongoAccountReadRepository;
import org.bson.Document;

import java.util.List;

public final class CompositionBoundaryFixtures {
    private CompositionBoundaryFixtures() {}

    public static final class ConstructsAdapter {
        private final MongoAccountReadRepository accounts;

        ConstructsAdapter(MongoCollection<Document> users) {
            accounts = new MongoAccountReadRepository(users);
        }
    }

    public static final class CallsAdapter {
        void read(MongoCollection<Document> users, String id) {
            new MongoAccountReadRepository(users).findById(id);
        }
    }

    public static final class ExposesAdapter {
        public MongoAccountReadRepository accounts(MongoCollection<Document> users) {
            return new MongoAccountReadRepository(users);
        }
    }

    public static final class ExposesDriver {
        public List<MongoCollection<Document>> collections() {
            return List.of();
        }
    }
}
