package com.ousl.insurance.assessment.controller;

import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.service.AiAssessmentPersistenceService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

@RestController
@Profile("direct & aws-ai & !local")
public class DirectAssessmentController {
    private final AiAssessmentPersistenceService service;

    private final byte[] token;

    public DirectAssessmentController(AiAssessmentPersistenceService service,
            @org.springframework.beans.factory.annotation.Value("${ASSESSMENT_UPLOAD_TOKEN}") String secret) {
        if (secret.isBlank() || secret.length() < 32) {
            throw new IllegalArgumentException("Set a random ASSESSMENT_UPLOAD_TOKEN of at least 32 characters");
        }
        token = secret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        this.service = service;
    }

    @PostMapping(path = "/api/assessments/analyze-image", consumes = "multipart/form-data")
    public AssessmentResponse upload(
            @RequestHeader(value = "X-Upload-Token", defaultValue = "") String supplied,
            @RequestParam("jobId") String jobId,
            @RequestParam("claimId") String claimId, @RequestParam("imageId") String imageId,
            @RequestPart("image") MultipartFile image) {
        if (!java.security.MessageDigest.isEqual(token,
                supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        for (String id : new String[]{jobId, claimId, imageId}) {
            if (!id.matches("[A-Za-z0-9_-]{1,255}")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid identifier");
            }
        }
        if (image.getSize() > 4L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.valueOf(413));
        }
        return service.processUpload(jobId, claimId, imageId, validatedBytes(image));
    }

    private byte[] validatedBytes(MultipartFile file) {
        try {
            byte[] bytes = file.getBytes();
            try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(in);
                if (readers.hasNext()) {
                    var reader = readers.next();
                    try {
                        if (Set.of("JPEG", "PNG").contains(reader.getFormatName().toUpperCase(java.util.Locale.ROOT))) {
                            reader.setInput(in, true, true);
                            int w = reader.getWidth(0), h = reader.getHeight(0);
                            if (w > 0 && h > 0 && w <= 4096 && h <= 4096 && reader.read(0) != null) {
                                return bytes;
                            }
                        }
                    } finally {
                        reader.dispose();
                    }
                }
            }
        } catch (IOException | RuntimeException invalidImage) {
            // Do not expose decoder details in the HTTP response.
        }
        throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Expected JPEG or PNG");
    }
}
