
FROM eclipse-temurin:17-jre-noble

WORKDIR /app

RUN apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get install -y \
       --no-install-recommends \
       --only-upgrade \
       libc-bin \
       libc6 \
       locales \
       login \
       passwd \
    && dpkg-query -W libc-bin libc6 locales login passwd \
    && rm -rf /var/lib/apt/lists/*

RUN groupadd --gid 10001 appgroup \
    && useradd --uid 10001 \
       --gid appgroup \
       --no-create-home \
       --home-dir /app \
       --shell /usr/sbin/nologin appuser

COPY --chown=10001:10001 \
    target/assessment-service-0.0.1-SNAPSHOT.jar \
    /app/assessment-service.jar

COPY certs/global-bundle.pem /app/certs/global-bundle.pem

USER 10001:10001

EXPOSE 8084

ENTRYPOINT ["java", "-jar", "/app/assessment-service.jar"]
