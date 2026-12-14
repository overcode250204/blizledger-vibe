# syntax=docker/dockerfile:1.7
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY common/pom.xml common/pom.xml
COPY common/src common/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -f common/pom.xml -DskipTests install
COPY api-gateway-service/pom.xml api-gateway-service/pom.xml
COPY api-gateway-service/src api-gateway-service/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -f api-gateway-service/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl && addgroup -S bizledger && adduser -S bizledger -G bizledger
WORKDIR /app
COPY --from=builder --chown=bizledger:bizledger /workspace/api-gateway-service/target/api-gateway-service-*.jar /app/app.jar
USER bizledger
EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
