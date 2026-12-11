
package com.ousl.insurance.assessment.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.aws")
public record AwsProperties(

        @NotBlank
        String region,

        @NotBlank
        String credentialsProfile,

        @Valid
        @NotNull
        Rekognition rekognition,

        @Valid
        @NotNull
        S3 s3

) {

    public record Rekognition(

            @NotBlank
            String projectVersionArn

    ) {
    }

    public record S3(

            @NotBlank
            String bucket,

            @NotBlank
            String imagePrefix

    ) {
    }
}
