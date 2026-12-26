package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.config.*;
import com.ousl.insurance.assessment.dto.AiAssessmentRequest;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Flow;
import software.amazon.awssdk.auth.credentials.*;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class Phase41CoverageTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private static final String TOKEN = "synthetic-test-value-01234567890123456789";
    private static final String KEY = "claims/claim/image.jpg";
    private static final String URL = "https://bucket.s3.ap-southeast-2.amazonaws.com/" + KEY + "?X-Amz-Signature=test";
    private final AiAssessmentRequest job = new AiAssessmentRequest("job", "claim", "image", "bucket", KEY);
    private Member03ImageClient client(String base, String token) {
        return new Member03ImageClient(new Member03Properties(base, token, "bucket", "ap-southeast-2", "claims///"), mapper);
    }
    private Member03Images legacy(String base, String token) {
        return new Member03Images(base, token, "bucket", mapper);
    }
    @Test void validatesLegacyJobs() {
        ClaimImageJob.validate(job, "bucket");
        assertThrows(IllegalArgumentException.class, () -> ClaimImageJob.validate(null, "bucket"));
        for (var bad : List.of(new AiAssessmentRequest(null,"claim","image","bucket",KEY),
                new AiAssessmentRequest("!","claim","image","bucket",KEY),
                new AiAssessmentRequest("job","claim",null,"bucket",KEY),
                new AiAssessmentRequest("job",null,"image","bucket",KEY),
                new AiAssessmentRequest("job","claim","image","other",KEY),
                new AiAssessmentRequest("job","claim","image","bucket",null),
                new AiAssessmentRequest("job","claim","image","bucket","other/image.jpg"),
                new AiAssessmentRequest("job","claim","image","bucket","claims/claim/image.exe"))) {
            assertThrows(IllegalArgumentException.class, () -> ClaimImageJob.validate(bad,"bucket"));
        }
    }
    @Test void validatesEndpoints() {
        for (String base : List.of("http://localhost", "http://127.0.0.1", "https://example.invalid///")) {
            assertDoesNotThrow(() -> client(base,TOKEN));
        }
        for (String base : List.of("relative", "https://user@example.invalid", "https://example.invalid?q=1", "https://example.invalid#x", "http://example.invalid")) {
            assertThrows(IllegalArgumentException.class, () -> client(base,TOKEN));
        }
        assertThrows(IllegalArgumentException.class, () -> client("https://example.invalid","short"));
        for (String base : List.of("relative/{imageId}", "https://user@example.invalid/{imageId}", "https://example.invalid/{imageId}#x", "https://example.invalid/no-placeholder", "http://example.invalid/{imageId}")) {
            assertThrows(IllegalArgumentException.class, () -> legacy(base,TOKEN));
        }
        assertThrows(IllegalArgumentException.class, () -> legacy("https://example.invalid/{imageId}",""));
        assertThrows(IllegalArgumentException.class, () -> legacy("https://example.invalid/{imageId}","short"));
        assertDoesNotThrow(() -> legacy("http://localhost/{imageId}",TOKEN));
        assertDoesNotThrow(() -> legacy("http://127.0.0.1/{imageId}",TOKEN));
    }
    private byte[] json(String url) { return mapper.writeValueAsBytes(java.util.Map.of("url",url)); }
    @Test void downloadsValidatedImagesWithoutNetwork() throws IOException {
        var modern = spy(client("https://example.invalid",TOKEN));
        var old = spy(legacy("https://example.invalid/{imageId}",TOKEN));
        byte[] jpeg = {-1,-40,-1};
        byte[] png = {-119,80,78,71,13,10,26,10};
        doReturn(json(URL)).when(modern).get(any(URI.class),eq(TOKEN),anyInt());
        doReturn(json(URL)).when(old).get(any(URI.class),eq(TOKEN),anyInt());
        doReturn(jpeg,png,new byte[]{1}).when(modern).get(eq(URI.create(URL)),isNull(),anyInt());
        doReturn(jpeg,png,new byte[]{1}).when(old).get(eq(URI.create(URL)),isNull(),anyInt());
        assertArrayEquals(jpeg,modern.downloadImage("image","bucket",KEY));
        assertArrayEquals(png,modern.downloadImage("image","bucket",KEY));
        assertThrows(IllegalStateException.class, () -> modern.downloadImage("image","bucket",KEY));
        assertArrayEquals(jpeg,old.fetch(job));
        assertArrayEquals(png,old.fetch(job));
        assertThrows(IllegalStateException.class, () -> old.fetch(job));
        for (String url : List.of(URL.replace("https:","http:"),URL.replace("bucket.s3","other.s3"),URL.replace("image.jpg","other.jpg"),URL+"#fragment",URL.split("\\?")[0],URL.replace("X-Amz-Signature","other"))) {
            doReturn(json(url)).when(modern).get(any(URI.class),eq(TOKEN),anyInt());
            doReturn(json(url)).when(old).get(any(URI.class),eq(TOKEN),anyInt());
            assertThrows(IllegalStateException.class, () -> modern.downloadImage("image","bucket",KEY));
            assertThrows(IllegalStateException.class, () -> old.fetch(job));
        }
    }
    @Test void rejectsInvalidDownloadReferences() {
        var c = client("https://example.invalid",TOKEN);
        assertThrows(IllegalArgumentException.class, () -> c.downloadImage(null,"bucket",KEY));
        assertThrows(IllegalArgumentException.class, () -> c.downloadImage("image","other",KEY));
        assertThrows(IllegalArgumentException.class, () -> c.downloadImage("image","bucket",null));
        assertThrows(IllegalArgumentException.class, () -> c.downloadImage("image","bucket","other/key"));
        assertThrows(IllegalArgumentException.class, () -> c.downloadImage("image","bucket","claims/claim/sub/image.jpg"));
        assertThrows(IllegalArgumentException.class, () -> c.downloadImage("image","bucket","claims/claim/image.exe"));
    }
    @Test void boundedBodyHandlesSuccessAndFailures() {
        var sub = mock(Flow.Subscription.class);
        var body = new Member03ImageClient.LimitedBody(3);
        body.onSubscribe(sub);
        body.onNext(List.of(ByteBuffer.wrap(new byte[]{1,2}),ByteBuffer.wrap(new byte[]{3})));
        body.onComplete();
        assertArrayEquals(new byte[]{1,2,3},body.getBody().toCompletableFuture().join());
        body.onNext(List.of(ByteBuffer.wrap(new byte[]{4})));
        var large = new Member03ImageClient.LimitedBody(1);
        large.onSubscribe(sub);
        large.onNext(List.of(ByteBuffer.wrap(new byte[]{1,2})));
        assertTrue(large.getBody().toCompletableFuture().isCompletedExceptionally());
        var rejected = new Member03ImageClient.LimitedBody(1);
        rejected.reject(); rejected.onSubscribe(sub);
        assertTrue(rejected.getBody().toCompletableFuture().isCompletedExceptionally());
        var empty = new Member03ImageClient.LimitedBody(1);
        empty.onComplete();
        assertTrue(empty.getBody().toCompletableFuture().isCompletedExceptionally());
        var error = new Member03ImageClient.LimitedBody(1);
        error.onError(new IOException());
        assertTrue(error.getBody().toCompletableFuture().isCompletedExceptionally());
    }
    @Test void credentialModesAndPublisherRetry() {
        var aws = new AwsProperties("ap-southeast-2","test",new AwsProperties.Rekognition("test"),new AwsProperties.S3("bucket","claims"));
        var config = new RekognitionConfig();
        try (var profile = (ProfileCredentialsProvider)config.awsCredentialsProvider(aws,"profile");
             var instance = (InstanceProfileCredentialsProvider)config.awsCredentialsProvider(aws,"instance-profile")) {
            assertNotNull(profile); assertNotNull(instance);
        }
        assertThrows(IllegalArgumentException.class, () -> config.awsCredentialsProvider(aws,"invalid"));
        var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create("test","test"));
        var outbox = mock(ResultOutboxService.class);
        for (String url : List.of("", "http://example.invalid", "https://example.invalid/q.fifo")) {
            assertThrows(IllegalArgumentException.class, () -> new ClaimResultPublisher(outbox,mapper,aws,credentials,url,""));
        }
        try (var sqs = new SqsConfig().sqsClient(aws,credentials)) { assertNotNull(sqs); }
        var publisher = new ClaimResultPublisher(outbox,mapper,aws,credentials,"https://example.invalid/q","");
        try {
            UUID first = UUID.randomUUID(), second = UUID.randomUUID();
            when(outbox.pendingIds()).thenReturn(List.of(first,second));
            publisher.publishPending();
            verify(outbox).deliver(eq(second),any());
            clearInvocations(outbox);
            doThrow(new IllegalStateException()).when(outbox).deliver(eq(first),any());
            publisher.publishPending();
            verify(outbox,never()).deliver(eq(second),any());
        } finally { publisher.close(); }
    }
}
