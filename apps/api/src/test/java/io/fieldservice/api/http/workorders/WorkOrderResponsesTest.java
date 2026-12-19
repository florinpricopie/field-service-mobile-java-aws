package io.fieldservice.api.http.workorders;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.fieldservice.api.http.common.HttpApi;
import io.fieldservice.api.http.common.WorkOrderResponses;
import io.fieldservice.api.workorders.contract.dto.CompletionReport;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;
import io.fieldservice.api.workorders.contract.dto.WorkOrderHistoryEntry;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class WorkOrderResponsesTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ID = "100000000000000000000001";
    private static final Instant SCHEDULED_AT = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant COMPLETED_AT = Instant.parse("2026-01-01T10:30:00.007Z");

    @Test
    void technicianDetailKeepsHistoryTimestampsAndTheSignedPhotoUrl() throws Exception {
        var summary = new WorkOrderSummary(ID, "Repair", "completed", SCHEDULED_AT, null);
        var history = List.of(new WorkOrderHistoryEntry("legacy_status", null, null),
                new WorkOrderHistoryEntry("assigned", SCHEDULED_AT, null),
                new WorkOrderHistoryEntry("completed", COMPLETED_AT, ID));
        var detail = new TechnicianDetail(summary, "1 Test Street", "Inspect valve", SCHEDULED_AT,
                history, new CompletionReport("Replaced valve", COMPLETED_AT, "https://photos.example.test/signed"));

        var response = HttpApi.json(200, WorkOrderResponses.technicianDetail(detail));
        assertEquals(JSON.readTree("""
                {
                  "id": "100000000000000000000001", "title": "Repair", "status": "completed",
                  "scheduledStartAt": "2026-01-01T10:00:00.000Z", "scheduledEndAt": null,
                  "address": "1 Test Street", "description": "Inspect valve", "startedAt": "2026-01-01T10:00:00.000Z",
                  "history": [
                    { "status": "legacy_status", "at": null, "actorId": null },
                    { "status": "assigned", "at": "2026-01-01T10:00:00.000Z", "actorId": null },
                    { "status": "completed", "at": "2026-01-01T10:30:00.007Z", "actorId": "100000000000000000000001" }
                  ],
                  "report": {
                    "note": "Replaced valve", "completedAt": "2026-01-01T10:30:00.007Z",
                    "photoUrl": "https://photos.example.test/signed"
                  }
                }
                """), JSON.readTree(response.getBody()));
    }

}
