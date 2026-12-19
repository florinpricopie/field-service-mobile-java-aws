package io.fieldservice.api.http.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.fieldservice.api.auth.contract.dto.Session;
import io.fieldservice.api.http.common.HttpApi;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class LoginResponseTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void aManagerWithoutMembershipKeepsANullCompanyAndOmitsTheTechnicianField() throws Exception {
        var session = new Session("test-token", 3_600,
                new Session.AccountView("manager-id", "Test Manager", "manager", null), null);
        var response = HttpApi.json(200, LoginResponse.from(session));

        assertEquals(JSON.readTree("""
                {
                  "accessToken": "test-token",
                  "expiresIn": 3600,
                  "user": { "id": "manager-id", "displayName": "Test Manager", "role": "manager", "companyId": null }
                }
                """), JSON.readTree(response.getBody()));
    }

    @Test
    void aTechnicianSessionIncludesTheTechnicianField() throws Exception {
        var session = new Session("test-token", 3_600,
                new Session.AccountView("tech-id", "Test Technician", "technician", null),
                new Session.TechnicianView("tech-id", "Test Technician"));
        var response = HttpApi.json(200, LoginResponse.from(session));

        assertEquals(JSON.readTree("""
                {
                  "accessToken": "test-token",
                  "expiresIn": 3600,
                  "user": { "id": "tech-id", "displayName": "Test Technician", "role": "technician", "companyId": null },
                  "technician": { "id": "tech-id", "displayName": "Test Technician" }
                }
                """), JSON.readTree(response.getBody()));
    }
}
