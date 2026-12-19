package io.fieldservice.api.workorders.contract;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public final class ReportPhotoLinkFailure extends RuntimeException {
    public ReportPhotoLinkFailure(RuntimeException cause) {
        super("The report photo is unavailable", cause);
    }
}
