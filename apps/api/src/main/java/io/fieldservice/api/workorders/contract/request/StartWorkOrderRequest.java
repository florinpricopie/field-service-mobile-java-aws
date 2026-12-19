package io.fieldservice.api.workorders.contract.request;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public record StartWorkOrderRequest(String orderId) {}
