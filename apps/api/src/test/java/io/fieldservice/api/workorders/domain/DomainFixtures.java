package io.fieldservice.api.workorders.domain;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.workorders.application.port.out.PhotoLinkSigner;

import java.util.List;

public final class DomainFixtures {
    private DomainFixtures() {}

    public record LocalState(List<WorkOrderStatus> statuses) {}

    public record ForeignIdentity(List<ManagerIdentity> managers) {}

    public record ApplicationPort(PhotoLinkSigner signer) {}
}
