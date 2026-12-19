package io.fieldservice.api.http.common;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.auth.contract.AuthFailure;
import io.fieldservice.api.shared.PersistenceFailure;
import io.fieldservice.api.shared.StorageFailure;
import io.fieldservice.api.workorders.contract.ReportPhotoLinkFailure;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class HttpErrors {
    private HttpErrors() {}

    public static APIGatewayV2HTTPResponse respond(Consumer<String> log, Supplier<APIGatewayV2HTTPResponse> action) {
        try {
            return action.get();
        } catch (AuthFailure failure) {
            return switch (failure.kind()) {
                case INVALID_INPUT -> error(400, failure.getMessage(), Map.of());
                case AUTHENTICATION_REQUIRED -> error(401, failure.getMessage(), Map.of("WWW-Authenticate", "Bearer"));
                case INVALID_CREDENTIALS -> error(401, failure.getMessage(), Map.of());
                case ACCESS_DENIED -> error(403, failure.getMessage(), Map.of());
            };
        } catch (HttpFailure failure) {
            return error(failure.kind().status(), failure.getMessage(), Map.of());
        } catch (WorkOrderFailure failure) {
            return workOrderFailure(failure, Map.of());
        } catch (ReportPhotoLinkFailure failure) {
            logFailure(log, "Report photo link failed", failure);
            return HttpApi.privateJson(503, Map.of("message", failure.getMessage()));
        } catch (PersistenceFailure failure) {
            logFailure(log, "MongoDB request failed", failure);
            return error(500, "Internal Server Error", Map.of());
        }
    }

    public static APIGatewayV2HTTPResponse completeReport(Consumer<String> log, Supplier<APIGatewayV2HTTPResponse> action) {
        try {
            return action.get();
        } catch (PersistenceFailure | StorageFailure | IllegalStateException failure) {
            logFailure(log, "Report completion failed", failure);
            return error(503, "The report could not be saved", Map.of());
        }
    }

    public static APIGatewayV2HTTPResponse health(Consumer<String> log, Runnable ping) {
        try {
            ping.run();
            return HttpApi.json(200, Map.of("status", "ok"));
        } catch (PersistenceFailure failure) {
            logFailure(log, "MongoDB health check failed", failure);
            return HttpApi.json(503, Map.of("status", "unavailable"));
        }
    }

    public static APIGatewayV2HTTPResponse notFound() {
        return error(404, "Not found", Map.of());
    }

    private static APIGatewayV2HTTPResponse workOrderFailure(WorkOrderFailure failure, Map<String, String> headers) {
        int status = switch (failure.kind()) {
            case INVALID_INPUT -> 400;
            case NOT_FOUND -> 404;
            case STATE_CONFLICT -> 409;
        };
        return error(status, failure.getMessage(), headers);
    }

    private static APIGatewayV2HTTPResponse error(int status, String message, Map<String, String> headers) {
        return HttpApi.json(status, Map.of("message", message), headers);
    }

    private static void logFailure(Consumer<String> log, String message, RuntimeException failure) {
        Throwable reported = failure;
        while ((reported instanceof StorageFailure || reported instanceof PersistenceFailure
                || reported instanceof ReportPhotoLinkFailure) && reported.getCause() != null) {
            reported = reported.getCause();
        }
        log.accept(message + " (" + reported.getClass().getSimpleName() + ")\n");
    }
}
