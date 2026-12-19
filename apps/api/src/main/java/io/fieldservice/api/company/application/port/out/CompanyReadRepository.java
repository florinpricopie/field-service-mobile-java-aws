package io.fieldservice.api.company.application.port.out;

import io.fieldservice.api.company.domain.CompanyOrder;
import io.fieldservice.api.company.domain.CompanyWorkView;

import java.util.Optional;

public interface CompanyReadRepository {
    CompanyWorkView companyWork(String companyId);

    Optional<CompanyOrder> companyOrder(String id, String companyId);
}
