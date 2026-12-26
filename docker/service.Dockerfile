# syntax=docker/dockerfile:1.7
# One Dockerfile for every JVM module. The build stage is identical for all of them, so BuildKit
# builds the Maven reactor once and each service image only copies its own jar.
FROM eclipse-temurin:21.0.13.1_2-jdk-noble AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY event-contracts/pom.xml event-contracts/
COPY fraud-sim/pom.xml fraud-sim/
COPY transaction-service/pom.xml transaction-service/
COPY risk-engine/pom.xml risk-engine/
COPY case-service/pom.xml case-service/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline -DexcludeReactor=true || true
COPY event-contracts event-contracts
COPY fraud-sim fraud-sim
COPY transaction-service transaction-service
COPY risk-engine risk-engine
COPY case-service case-service
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests -DskipITs

FROM eclipse-temurin:21.0.13.1_2-jre-noble
ARG JAR
RUN groupadd --system app && useradd --system --gid app app
WORKDIR /app
COPY --from=build /src/${JAR} /app/app.jar
USER app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
