
# Insurance AI Damage Assessment Microservice

OUSL Cloud Computing Case Study 3

## Overview

This microservice performs preliminary vehicle damage
assessment using Amazon Rekognition Custom Labels.

Vehicle photographs are stored in Amazon S3.
Assessment requests can be submitted through a REST API
or automatically received through Amazon SQS.

## Technologies

- Java 17
- Spring Boot
- Spring Data JPA
- H2 Database
- Amazon RDS PostgreSQL
- Amazon Rekognition
- Amazon S3
- Amazon SQS
- Eureka Service Discovery
- Maven
- JUnit
- Mockito
- JaCoCo
- GitHub Actions
- SonarQube Cloud

## Damage Rate Card

| Damage Type | Estimated Cost (LKR) |
|---|---:|
| Bumper_Damage | 25000 |
| Windscreen_Damage | 65000 |

Uncertain AI predictions are flagged without
generating a misleading repair estimate.

## REST API

Default port: 8084

- POST /api/assessments/simulate
- POST /api/assessments/ai
- GET /api/assessments
- GET /api/assessments/{id}
- GET /api/assessments/claim/{claimId}
- GET /actuator/health

## Application Profiles

- local: Simulated assessment with H2
- aws-ai: Actual AWS Rekognition assessment
- sqs: Automatic SQS processing
- eureka: Service discovery
- rds: PostgreSQL database

## Build and Test

Run:

    mvn clean verify

JaCoCo coverage report:

    target/site/jacoco/index.html

## Local Execution

    mvn spring-boot:run -Dspring-boot.run.profiles=local

## Security

AWS credentials and database passwords must be supplied
externally and must not be committed to the repository.

## Project Scope

This is an academic cloud computing prototype.
AI-generated repair estimates are preliminary.
The trained model has known classification limitations.
