# syntax=docker/dockerfile:1.7
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY common/pom.xml common/pom.xml
COPY common/src common/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -f common/pom.xml -DskipTests install
COPY identity-service/pom.xml identity-service/pom.xml
COPY identity-service/src identity-service/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -f identity-service/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl && addgroup -S bizledger && adduser -S bizledger -G bizledger
WORKDIR /app
COPY --from=builder --chown=bizledger:bizledger /workspace/identity-service/target/identity-service-*.jar /app/app.jar
USER bizledger
EXPOSE 8081
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
