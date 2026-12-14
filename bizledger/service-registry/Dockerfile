# syntax=docker/dockerfile:1.7
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY service-registry/pom.xml service-registry/pom.xml
COPY service-registry/src service-registry/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -f service-registry/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl && addgroup -S bizledger && adduser -S bizledger -G bizledger
WORKDIR /app
COPY --from=builder --chown=bizledger:bizledger /workspace/service-registry/target/service-registry-*.jar /app/app.jar
USER bizledger
EXPOSE 8761
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
