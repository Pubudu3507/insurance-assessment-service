package com.ousl.insurance.assessment.config;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
@Validated
@ConfigurationProperties(prefix="app.integration.member03")
public record Member03Properties(@NotBlank String baseUrl, @NotBlank String imageToken,
    @NotBlank String bucket, @NotBlank String region, @NotBlank String imagePrefix) {}
