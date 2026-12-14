# syntax=docker/dockerfile:1.7
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY config-server/pom.xml config-server/pom.xml
COPY config-server/src config-server/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -f config-server/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl && addgroup -S bizledger && adduser -S bizledger -G bizledger
WORKDIR /app
COPY --from=builder --chown=bizledger:bizledger /workspace/config-server/target/config-server-*.jar /app/app.jar
USER bizledger
EXPOSE 8888
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
