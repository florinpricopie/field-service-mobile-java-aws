package io.fieldservice.api.company.application.port.in;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.company.contract.dto.CompanyWork;
import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public interface ListCompanyWorkUseCase {
    CompanyWork execute(ManagerIdentity manager);
}
