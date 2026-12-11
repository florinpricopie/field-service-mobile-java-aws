package io.fieldservice.api.workordersreports;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.mongodb.MongoException;
import io.fieldservice.api.ApiFailure;
import io.fieldservice.api.auth.TechnicianAccess;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;
import io.fieldservice.api.workordersreports.r2.R2PhotoLinks;
import org.bson.types.ObjectId;
import software.amazon.awssdk.core.exception.SdkException;

import java.util.Map;

public final class ReportPhotoGetHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private static final String PRIVATE_CACHE = "private, no-store";
    private static final Map<String, String> PRIVATE_JSON_HEADERS = Map.of(
            "Content-Type", "application/json; charset=utf-8", "Cache-Control", PRIVATE_CACHE);

    private final TechnicianAccess access;
    private final WorkOrderReportService reports;
    private R2PhotoLinks photoLinks;

    public ReportPhotoGetHandler() {
        var database = ApiConfiguration.connectToMongo();
        access = new TechnicianAccess(database);
        reports = new WorkOrderReportService(database.getCollection("workOrders"));
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpApi.respond(context, () -> reportPhoto(event, context));
    }

    private APIGatewayV2HTTPResponse reportPhoto(APIGatewayV2HTTPEvent event, Context context) {
        ObjectId technicianId = access.requireTechnician(event);
        ObjectId id = HttpApi.pathId(event);
        try {
            String key = reports.photoKey(id, technicianId);
            if (photoLinks == null) {
                photoLinks = R2PhotoLinks.fromEnvironment();
            }
            String url = photoLinks.presignRead(key);
            return APIGatewayV2HTTPResponse.builder().withStatusCode(302)
                    .withHeaders(Map.of("Location", url, "Cache-Control", PRIVATE_CACHE)).build();
        } catch (ApiFailure failure) {
            return HttpApi.json(failure.status(), Map.of("message", failure.getMessage()), PRIVATE_JSON_HEADERS);
        } catch (MongoException | SdkException | IllegalStateException failure) {
            context.getLogger().log("Report photo link failed (" + failure.getClass().getSimpleName() + ")\n");
            return HttpApi.json(503, Map.of("message", "The report photo is unavailable"), PRIVATE_JSON_HEADERS);
        }
    }
}
