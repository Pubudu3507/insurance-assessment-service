package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.config.Member03Properties;
import com.ousl.insurance.assessment.dto.PresignedUrlResponse;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("jobs & aws-ai & sqs & !local")
public class Member03ImageClient {
    private final Member03Properties properties;
    private final JsonMapper mapper;
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    public Member03ImageClient(Member03Properties properties, JsonMapper mapper) {
        this.properties=properties;
        this.mapper=mapper;
        this.baseUrl=stripTrailingSlashes(properties.baseUrl());
        URI uri=URI.create(baseUrl);
        boolean loopback="http".equals(uri.getScheme()) &&
            ("localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost()));
        if (uri.getHost()==null || uri.getUserInfo()!=null || uri.getQuery()!=null ||
            uri.getFragment()!=null || !(loopback || "https".equals(uri.getScheme())) ||
            properties.imageToken().length()<32)
            throw new IllegalArgumentException("Invalid Member 03 configuration");
    }
    static void validateReference(Member03Properties p, String jobId, String claimId,
            String imageId, String bucket, String key) {
        String prefix=stripTrailingSlashes(p.imagePrefix())+"/";
        if (!validId(jobId) || !validId(claimId) || !validId(imageId) ||
            !p.bucket().equals(bucket) || key==null || key.length()>1024 ||
            !key.startsWith(prefix+claimId+"/") ||
            !key.substring((prefix+claimId+"/").length()).matches("[A-Za-z0-9_-]{1,255}\\.(?i:jpe?g|png)"))
            throw new IllegalArgumentException("Invalid claim image reference");
    }
    private static String stripTrailingSlashes(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(0, end);
    }

    private static boolean validId(String id) {
        return id!=null && id.matches("[A-Za-z0-9_-]{1,255}");
    }
    public void validateJob(com.ousl.insurance.assessment.dto.AiAssessmentRequest job) {
        validateReference(properties, job.jobId(), job.claimId(), job.imageId(), job.bucket(), job.objectKey());
    }
    public byte[] downloadImage(String imageId, String bucket, String objectKey) {
        String prefix=stripTrailingSlashes(properties.imagePrefix())+"/";
        if (!validId(imageId) || !properties.bucket().equals(bucket) || objectKey==null ||
            !objectKey.startsWith(prefix)) throw new IllegalArgumentException("Invalid image reference");
        String[] parts=objectKey.substring(prefix.length()).split("/",-1);
        if (parts.length!=2) throw new IllegalArgumentException("Invalid image path");
        validateReference(properties,imageId,parts[0],imageId,bucket,objectKey);
        try {
            URI endpoint=URI.create(baseUrl+"/api/images/"+imageId+"/presigned-url");
            var response=mapper.readValue(get(endpoint,properties.imageToken(),16384),PresignedUrlResponse.class);
            URI url=URI.create(response.url());
            String host=bucket+".s3."+properties.region()+".amazonaws.com";
            if (!"https".equals(url.getScheme()) || !host.equals(url.getRawAuthority()) ||
                !("/"+objectKey).equals(url.getRawPath()) || url.getFragment()!=null ||
                url.getRawQuery()==null || !url.getRawQuery().contains("X-Amz-Signature="))
                throw new IOException();
            byte[] bytes=get(url,null,4*1024*1024);
            boolean jpeg=bytes.length>=3 && bytes[0]==-1 && bytes[1]==-40 && bytes[2]==-1;
            boolean png=bytes.length>=8 && Arrays.equals(Arrays.copyOf(bytes,8),
                new byte[]{-119,80,78,71,13,10,26,10});
            if (!jpeg && !png) throw new IOException();
            return bytes;
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Member 03 image retrieval failed");
        }
    }
    byte[] get(URI uri, String token, int limit) throws IOException {
        var builder = HttpRequest.newBuilder(uri).GET().timeout(Duration.ofSeconds(45));
        if (token != null) builder.header("X-Image-Token", token);
        var future = http.sendAsync(builder.build(), info -> {
            var subscriber = new LimitedBody(limit);
            if (info.statusCode() != 200 ||
                    info.headers().firstValueAsLong("Content-Length").orElse(-1) > limit) {
                subscriber.reject();
            }
            return subscriber;
        });
        try {
            return future.get(45, TimeUnit.SECONDS).body();
        } catch (InterruptedException ex) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("Image request interrupted");
        } catch (ExecutionException | TimeoutException ex) {
            future.cancel(true);
            throw new IOException("Image request failed or timed out");
        }
    }

    // Bound the body while it is being received, not after buffering it.
    static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final ByteArrayOutputStream output = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private Flow.Subscription subscription;
        private boolean rejected;
        LimitedBody(int limit) { this.limit = limit; }
        void reject() { rejected = true; }
        public CompletionStage<byte[]> getBody() { return result; }
        public void onSubscribe(Flow.Subscription sub) {
            subscription = sub;
            if (rejected) fail(); else sub.request(1);
        }
        public void onNext(List<ByteBuffer> buffers) {
            if (result.isDone()) return;
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > limit - output.size()) { fail(); return; }
                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                output.writeBytes(chunk);
            }
            subscription.request(1);
        }
        private void fail() {
            subscription.cancel();
            result.completeExceptionally(new IOException("Invalid response body"));
        }
        public void onError(Throwable error) { result.completeExceptionally(error); }
        public void onComplete() {
            if (output.size() == 0) result.completeExceptionally(new IOException("Empty response"));
            else result.complete(output.toByteArray());
        }
    }
}
