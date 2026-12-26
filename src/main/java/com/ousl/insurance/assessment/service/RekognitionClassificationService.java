package com.ousl.insurance.assessment.service;

import java.util.Comparator;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import com.ousl.insurance.assessment.config.AwsProperties;
import com.ousl.insurance.assessment.exception.AiClassificationException;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.rekognition.RekognitionClient;
import software.amazon.awssdk.services.rekognition.model.CustomLabel;
import software.amazon.awssdk.services.rekognition.model.DetectCustomLabelsRequest;
import software.amazon.awssdk.services.rekognition.model.DetectCustomLabelsResponse;
import software.amazon.awssdk.services.rekognition.model.Image;
import software.amazon.awssdk.services.rekognition.model.S3Object;

@Service
@Profile("aws-ai")
public class RekognitionClassificationService {

    private final RekognitionClient rekognitionClient;
    private final AwsProperties awsProperties;

    public RekognitionClassificationService(
            RekognitionClient rekognitionClient,
            AwsProperties awsProperties) {

        this.rekognitionClient = rekognitionClient;
        this.awsProperties = awsProperties;
    }

    public List<AiLabelPrediction> classify(
            String bucket,
            String objectKey) {

        // 1. Validate the supplied image location
        validateImageLocation(bucket, objectKey);

        // 2. Create an S3 object reference
        S3Object s3Object = S3Object.builder()
                .bucket(bucket)
                .name(objectKey)
                .build();

        // 3. Prepare the image reference
        Image image = Image.builder()
                .s3Object(s3Object)
                .build();

        return detect(image);
    }

    public List<AiLabelPrediction> classifyBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > 4 * 1024 * 1024)
            throw new IllegalArgumentException("Invalid image size");
        Image image = Image.builder()
                .bytes(software.amazon.awssdk.core.SdkBytes.fromByteArray(bytes))
                .build();
        return detect(image);
    }

    private List<AiLabelPrediction> detect(Image image) {
        DetectCustomLabelsRequest request =
                DetectCustomLabelsRequest.builder()
                        .projectVersionArn(
                                awsProperties.rekognition()
                                        .projectVersionArn()
                        )
                        .image(image)
                        .minConfidence(0.0f)
                        .build();

        // 5. Execute the actual AWS AI prediction
        DetectCustomLabelsResponse response;

        try {

            response = rekognitionClient
                    .detectCustomLabels(request);

        } catch (SdkException exception) {

            throw new AiClassificationException(
                    "AWS Rekognition classification failed.",
                    exception
            );
        }

        // 6. Convert AWS results into internal predictions
        // 7. Sort predictions by confidence, highest first
        return response.customLabels()
                .stream()
                .map(this::toPrediction)
                .sorted(
                        Comparator.comparingDouble(
                                AiLabelPrediction::confidence
                        ).reversed()
                )
                .toList();
    }

    private AiLabelPrediction toPrediction(
            CustomLabel customLabel) {

        String name = customLabel.name();
        Float confidence = customLabel.confidence();

        if (name == null
                || name.isBlank()
                || confidence == null
                || !Float.isFinite(confidence)
                || confidence < 0.0f
                || confidence > 100.0f) {

            throw new AiClassificationException(
                    "Invalid prediction received from AWS."
            );
        }

        return new AiLabelPrediction(
                name,
                confidence
        );
    }

    private void validateImageLocation(
            String bucket,
            String objectKey) {

        if (bucket == null || bucket.isBlank()) {

            throw new IllegalArgumentException(
                    "S3 bucket name is required."
            );
        }

        if (objectKey == null || objectKey.isBlank()) {

            throw new IllegalArgumentException(
                    "S3 object key is required."
            );
        }

        // Restrict access to our configured S3 bucket
        if (!awsProperties.s3()
                .bucket()
                .equals(bucket)) {

            throw new IllegalArgumentException(
                    "The supplied S3 bucket is not allowed."
            );
        }

        String allowedPrefix =
                awsProperties.s3().imagePrefix();

        if (!allowedPrefix.endsWith("/")) {
            allowedPrefix += "/";
        }

        // Restrict access to our configured image folder
        if (!objectKey.startsWith(allowedPrefix)
                || objectKey.equals(allowedPrefix)
                || objectKey.endsWith("/")) {

            throw new IllegalArgumentException(
                    "The supplied S3 image key is not allowed."
            );
        }
    }
}
