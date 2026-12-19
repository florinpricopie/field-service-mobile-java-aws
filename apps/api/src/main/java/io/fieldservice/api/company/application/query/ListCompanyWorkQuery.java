package io.fieldservice.api.company.application.query;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.company.application.CompanyWorkMapper;
import io.fieldservice.api.company.application.port.in.ListCompanyWorkUseCase;
import io.fieldservice.api.company.application.port.out.CompanyReadRepository;
import io.fieldservice.api.company.contract.dto.CompanyWork;

public final class ListCompanyWorkQuery implements ListCompanyWorkUseCase {
    private final CompanyReadRepository reads;

    public ListCompanyWorkQuery(CompanyReadRepository reads) {
        this.reads = reads;
    }

    @Override
    public CompanyWork execute(ManagerIdentity manager) {
        return CompanyWorkMapper.toWork(reads.companyWork(manager.companyId()));
    }
}
