
package com.ousl.insurance.assessment.config;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("aws-ai & sqs & !local")
public class SqsConfig {

    private static final Logger log =
            LoggerFactory.getLogger(SqsConfig.class);

    @Bean(destroyMethod = "close")
    public SqsClient sqsClient(
            AwsProperties awsProperties,
            ProfileCredentialsProvider awsCredentialsProvider) {

        SqsClient client = SqsClient.builder()

                .region(
                        Region.of(awsProperties.region())
                )

                .credentialsProvider(
                        awsCredentialsProvider
                )

                .overrideConfiguration(builder ->
                        builder
                                .apiCallTimeout(
                                        Duration.ofSeconds(60)
                                )
                                .apiCallAttemptTimeout(
                                        Duration.ofSeconds(30)
                                )
                )

                .build();

        log.info(
                "Amazon SQS client initialized. Region: {}",
                awsProperties.region()
        );

        return client;
    }
}
