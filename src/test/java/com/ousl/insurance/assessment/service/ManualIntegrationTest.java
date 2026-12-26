package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.dto.*;
import com.ousl.insurance.assessment.model.*;
import com.ousl.insurance.assessment.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:manual_integration_test",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class ManualIntegrationTest {
    @Autowired ManualAssessmentService manual;
    @Autowired AssessmentRepository assessments;
    @Autowired ResultOutboxRepository events;
    @Autowired ResultOutboxService outbox;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired MockMvc mvc;
    @Autowired JsonMapper mapper;

    @BeforeEach void clear() {
        events.deleteAll();
        assessments.deleteAll();
    }

    private AssessmentResponse add(String type) {
        return manual.add(new ManualAssessmentRequest("JOB-1", "CLM-1", "IMG-1", type));
    }

    @Test void manualAddUsesFixedRateAndQueuesExactEvent() {
        var a = add("Bumper_Damage");
        assertEquals(25000, a.totalEstimatedLkr());
        assertEquals(1, a.version());
        assertFalse(a.reviewRequired());
        assertEquals(a.assessmentId(), add("Bumper_Damage").assessmentId());
        assertEquals(1, events.count());
        var event = events.findAll().get(0).toEvent();
        var json = mapper.readTree(mapper.writeValueAsString(event));
        assertEquals(5, json.size());
        assertEquals("IMG-1", json.get("image_id").asText());
        assertEquals(a.assessmentId().toString(), json.get("assessment_id").asText());
        assertEquals("COMPLETED", json.get("assessment_status").asText());
        assertEquals(1, json.get("version").asInt());
        assertFalse(json.get("review_required").asBoolean());
    }

    @Test void uncertainAssessmentCanBeCorrectedWithoutAi() {
        Assessment a = new Assessment("JOB-1", "CLM-1", "IMG-1");
        a.markReviewRequired(ManualReviewReason.LOW_CONFIDENCE);
        UUID id = new TransactionTemplate(transactionManager).execute(status -> {
            var saved = assessments.saveAndFlush(a);
            outbox.enqueue(saved);
            return saved.getAssessmentId();
        });
        var corrected = manual.edit(id, new ManualCorrectionRequest("Windscreen_Damage", 1));
        assertEquals(65000, corrected.totalEstimatedLkr());
        assertEquals(2, corrected.version());
        assertFalse(corrected.reviewRequired());
        assertEquals(2, events.count());
        assertThrows(IllegalStateException.class, () -> manual.edit(id,
                new ManualCorrectionRequest("Bumper_Damage", 1)));
        var repeat = manual.edit(id, new ManualCorrectionRequest("Windscreen_Damage", null));
        assertEquals(2, repeat.version());
        assertEquals(2, events.count());
        var noDamage = manual.edit(id, new ManualCorrectionRequest("No_Target_Damage", 2));
        assertEquals(0, noDamage.totalEstimatedLkr());
        assertTrue(noDamage.detectedDamages().isEmpty());
        assertEquals(3, noDamage.version());
    }

    @Test void confirmedNoTargetHasZeroEstimate() {
        var a = add("No_Target_Damage");
        assertEquals(0, a.totalEstimatedLkr());
        assertEquals(AssessmentStatus.COMPLETED, a.assessmentStatus());
        assertFalse(a.reviewRequired());
        assertTrue(a.detectedDamages().isEmpty());
    }

    @Test void publishingFailureRetainsEventAndRetryRemovesIt() {
        add("Bumper_Damage");
        var id = outbox.pendingIds().get(0);
        assertThrows(IllegalStateException.class, () -> outbox.deliver(id, event -> {
            throw new IllegalStateException("test queue unavailable");
        }));
        assertEquals(1, events.count());
        outbox.deliver(id, event -> assertEquals("IMG-1", event.imageId()));
        assertEquals(0, events.count());
        outbox.deliver(id, event -> fail("Already sent"));
    }

    @Test void manualApiAddEditGetAndInvalidType() throws Exception {
        String body = """
                {"jobId":"JOB-1","claimId":"CLM-1","imageId":"IMG-1","damage_type":"Bumper_Damage"}
                """;
        var result = mvc.perform(post("/api/assessments").contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_estimated_lkr").value(25000))
                .andReturn();
        String id = mapper.readTree(result.getResponse().getContentAsString())
                .get("assessmentId").asText();
        mvc.perform(put("/api/assessments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"damage_type\":\"Windscreen_Damage\",\"expected_version\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.total_estimated_lkr").value(65000));
        mvc.perform(get("/api/assessments/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewRequired").value(false));
        mvc.perform(put("/api/assessments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"damage_type\":\"Headlight_Broken\"}"))
                .andExpect(status().isBadRequest());
    }
}
