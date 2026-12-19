package io.fieldservice.api.http.auth;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.fieldservice.api.auth.contract.dto.Session;

record LoginResponse(String accessToken, int expiresIn, Session.AccountView user,
                     @JsonInclude(JsonInclude.Include.NON_NULL) Session.TechnicianView technician) {
    static LoginResponse from(Session session) {
        return new LoginResponse(session.accessToken(), session.expiresIn(), session.account(), session.technician());
    }
}
