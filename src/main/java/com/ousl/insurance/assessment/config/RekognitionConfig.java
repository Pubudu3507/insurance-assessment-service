package com.ousl.insurance.assessment.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.InstanceProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import org.springframework.beans.factory.annotation.Value;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.rekognition.RekognitionClient;

@Configuration(proxyBeanMethods = false)
@Profile("aws-ai")
@EnableConfigurationProperties(AwsProperties.class)
public class RekognitionConfig {

    private static final Logger logger =
            LoggerFactory.getLogger(RekognitionConfig.class);

    @Bean(destroyMethod = "close")
    public AwsCredentialsProvider awsCredentialsProvider(
            AwsProperties awsProperties,
            @Value("${app.aws.credentials-mode:profile}") String mode) {

        logger.info("AWS credential mode: {}", mode);
        return switch (mode) {
            case "profile" -> ProfileCredentialsProvider.builder()
                    .profileName(awsProperties.credentialsProfile()).build();
            case "instance-profile" -> InstanceProfileCredentialsProvider.create();
            default -> throw new IllegalArgumentException("Unsupported AWS credential mode");
        };
    }

    @Bean(destroyMethod = "close")
    public RekognitionClient rekognitionClient(
            AwsProperties awsProperties,
            AwsCredentialsProvider awsCredentialsProvider) {

        RekognitionClient client = RekognitionClient.builder()
                .region(Region.of(awsProperties.region()))
                .credentialsProvider(awsCredentialsProvider)
                .build();

        logger.info(
                "AWS Rekognition client initialized. Region: {}",
                awsProperties.region()
        );

        return client;
    }
}
