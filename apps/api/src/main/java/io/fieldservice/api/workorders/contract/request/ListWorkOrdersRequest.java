package io.fieldservice.api.workorders.contract.request;

import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;

import static java.util.Objects.requireNonNull;

@ModuleApi
public sealed interface ListWorkOrdersRequest {
    @ModuleApi
    record Inbox(ManagerIdentity manager) implements ListWorkOrdersRequest {
        public Inbox {
            requireNonNull(manager);
        }
    }

    @ModuleApi
    record Assigned(TechnicianIdentity technician) implements ListWorkOrdersRequest {
        public Assigned {
            requireNonNull(technician);
        }
    }
}
