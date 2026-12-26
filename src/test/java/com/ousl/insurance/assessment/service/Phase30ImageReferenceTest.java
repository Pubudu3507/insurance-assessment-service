package com.ousl.insurance.assessment.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.ousl.insurance.assessment.dto.*;
import com.ousl.insurance.assessment.config.Member03Properties;
import tools.jackson.databind.json.JsonMapper;

class Phase30ImageReferenceTest {
    private final Member03Properties props = new Member03Properties("https://example.invalid","test-only-token-01234567890123456789","bucket","us-east-1","claims");
    @Test void acceptsMatchingClaim() {
        assertDoesNotThrow(() -> Member03ImageClient.validateReference(props,"job1","claim1","img1","bucket","claims/claim1/img1.jpg"));
    }
    @Test void rejectsOtherClaim() {
        assertThrows(IllegalArgumentException.class, () -> Member03ImageClient.validateReference(props,"job1","claim1","img1","bucket","claims/claim2/img1.jpg"));
    }
    @Test void rejectsTraversal() {
        assertThrows(IllegalArgumentException.class, () -> Member03ImageClient.validateReference(props,"job1","claim1","img1","bucket","claims/claim1/../img1.jpg"));
    }
    @Test void rejectsInsecureRemoteEndpoint() {
        var bad = new Member03Properties("http://example.invalid",props.imageToken(),props.bucket(),props.region(),props.imagePrefix());
        assertThrows(IllegalArgumentException.class, () -> new Member03ImageClient(bad,JsonMapper.builder().build()));
    }
}
