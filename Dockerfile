# Multi-stage deterministic build with pinned base images
FROM maven:3.9.11-eclipse-temurin-17 AS builder

WORKDIR /workspace

# Cache dependencies cleanly before copying application source
COPY pom.xml ./
RUN mvn -B dependency:go-offline

COPY src ./src
COPY data ./data
RUN mvn -B package -DskipTests

FROM eclipse-temurin:17.0.14_7-jre-jammy

WORKDIR /app
COPY --from=builder /workspace/target/bond-pricing-engine.jar /app/bond-pricing-engine.jar
COPY --from=builder /workspace/data /app/data
RUN mkdir -p /app/bench

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/bond-pricing-engine.jar"]
CMD ["cli"]
