package io.fieldservice.api.workordersreports;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.mongodb.MongoException;
import io.fieldservice.api.auth.TechnicianAccess;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;
import io.fieldservice.api.workordersreports.r2.R2PhotoStorage;
import org.bson.types.ObjectId;
import software.amazon.awssdk.core.exception.SdkException;

import java.util.Map;

public final class CompleteWorkOrderHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final TechnicianAccess access;
    private final WorkOrderReportService reports;
    private R2PhotoStorage storage;

    public CompleteWorkOrderHandler() {
        var database = ApiConfiguration.connectToMongo();
        access = new TechnicianAccess(database);
        reports = new WorkOrderReportService(database.getCollection("workOrders"));
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpApi.respond(context, () -> complete(event, context));
    }

    private APIGatewayV2HTTPResponse complete(APIGatewayV2HTTPEvent event, Context context) {
        ObjectId technicianId = access.requireTechnician(event);
        ObjectId id = HttpApi.pathId(event);
        ReportUpload upload = ReportUpload.read(HttpApi.header(event, "Content-Type"), event.getBody(),
                Boolean.TRUE.equals(event.getIsBase64Encoded()));
        try {
            return HttpApi.json(200, reports.complete(id, technicianId, upload, this::photoStorage));
        } catch (MongoException | SdkException | IllegalStateException failure) {
            context.getLogger().log("Report completion failed (" + failure.getClass().getSimpleName() + ")\n");
            return HttpApi.json(503, Map.of("message", "The report could not be saved"));
        }
    }

    private R2PhotoStorage photoStorage() {
        if (storage == null) {
            storage = R2PhotoStorage.fromEnvironment();
        }
        return storage;
    }
}
