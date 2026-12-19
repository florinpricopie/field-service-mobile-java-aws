package io.fieldservice.api.http.system;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.http.common.HttpErrors;

public final class HealthHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final Runnable ping;

    public HealthHandler() {
        this(LambdaComposition.health());
    }

    public HealthHandler(Runnable ping) {
        this.ping = ping;
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpErrors.health(message -> context.getLogger().log(message), ping);
    }
}
