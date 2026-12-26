package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.dto.AiAssessmentRequest;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.json.JsonMapper;

public class Member03Images {
    private final String template;
    private final String token;
    private final String bucket;
    private final JsonMapper mapper;

    public Member03Images(@Value("${MEMBER03_URL_TEMPLATE}") String template,
            @Value("${MEMBER03_API_TOKEN}") String token, @Value("${app.jobs.bucket}") String bucket,
            JsonMapper mapper) {
        URI endpoint = URI.create(template.replace("{imageId}", "test"));
        boolean loopback = "http".equals(endpoint.getScheme()) &&
                ("127.0.0.1".equals(endpoint.getHost()) || "localhost".equals(endpoint.getHost()));
        if (endpoint.getHost() == null || endpoint.getUserInfo()!=null || endpoint.getFragment()!=null ||
                !endpoint.getPath().contains("test") || !template.contains("/{imageId}") ||
                !(loopback || "https".equals(endpoint.getScheme())) || token.isBlank() || token.length()<32) {
            throw new IllegalArgumentException("Check Member 03 endpoint and token");
        }
        this.template = template;
        this.token = token;
        this.bucket = bucket;
        this.mapper = mapper;
    }

    public void validate(AiAssessmentRequest job) {
        ClaimImageJob.validate(job, bucket);
    }

    public byte[] fetch(AiAssessmentRequest job) {
        validate(job);
        try {
            URI endpoint = URI.create(template.replace("{imageId}", job.imageId()));
            byte[] json = get(endpoint, token, 32768);
            URI url = URI.create(mapper.readTree(json).path("url").asString(""));
            if (!"https".equals(url.getScheme()) ||
                    !(bucket + ".s3.ap-southeast-2.amazonaws.com").equals(url.getRawAuthority()) ||
                    !("/" + job.objectKey()).equals(url.getRawPath()) ||
                    url.getRawFragment()!=null || url.getRawQuery()==null ||
                    !url.getRawQuery().contains("X-Amz-Signature=")) {
                throw new IOException();
            }
            byte[] data = get(url, null, 4*1024*1024);
            boolean jpeg = data.length>=3 && data[0]==-1 && data[1]==-40 && data[2]==-1;
            boolean png = data.length>=8 && Arrays.equals(Arrays.copyOf(data,8),
                    new byte[]{-119,80,78,71,13,10,26,10});
            if (!jpeg && !png) throw new IOException();
            return data;
        } catch (IOException | RuntimeException ex) {
            // Never propagate a URL, its signature or the API token to logs.
            throw new IllegalStateException("Claim image retrieval failed");
        }
    }

    byte[] get(URI uri, String apiToken, int limit) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)uri.toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(15000);
            if (apiToken != null) connection.setRequestProperty("X-Image-Token", apiToken);
            if (connection.getResponseCode()!=200 || connection.getContentLengthLong()>limit) throw new IOException();
            try (var stream = connection.getInputStream()) {
                byte[] bytes = stream.readNBytes(limit+1);
                if (bytes.length==0 || bytes.length>limit) throw new IOException();
                return bytes;
            }
        } finally {
            connection.disconnect();
        }
    }
}
