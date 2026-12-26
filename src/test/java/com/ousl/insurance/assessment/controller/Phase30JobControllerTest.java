package com.ousl.insurance.assessment.controller;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.ousl.insurance.assessment.dto.*;
import com.ousl.insurance.assessment.config.Member03Properties;
import tools.jackson.databind.json.JsonMapper;
import com.ousl.insurance.assessment.service.AssessmentJobPublisher;

class Phase30JobControllerTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final AssessmentJobPublisher publisher = mock(AssessmentJobPublisher.class);
    private final String token = "test-only-token-01234567890123456789";
    private final AssessmentJobController controller = new AssessmentJobController(publisher, mapper, token);
    private final QueuedAssessmentRequest job = new QueuedAssessmentRequest("job1","claim1","img1","bucket","claims/claim1/img1.jpg");
    @Test void wrongTokenRejected() {
        assertEquals(401, controller.submit("wrong", mapper.valueToTree(job)).getStatusCode().value());
        verifyNoInteractions(publisher);
    }
    @Test void validJobAccepted() {
        when(publisher.publish(job)).thenReturn(new QueuedAssessmentResponse("job1","msg1","QUEUED"));
        assertEquals(202, controller.submit(token, mapper.valueToTree(job)).getStatusCode().value());
        verify(publisher).publish(job);
    }
    @Test void missingFieldsRejected() {
        assertEquals(400, controller.submit(token, mapper.createObjectNode()).getStatusCode().value());
        verifyNoInteractions(publisher);
    }
    @Test void unavailableQueueReturns503() {
        when(publisher.publish(job)).thenThrow(new IllegalStateException());
        assertEquals(503, controller.submit(token, mapper.valueToTree(job)).getStatusCode().value());
    }
}
