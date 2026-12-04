FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline

COPY src ./src
COPY tests ./tests
RUN mvn -B -ntp package

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

COPY --from=builder /build/target/bond-pricing-engine-1.0.0.jar /app/app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseG1GC", "-jar", "/app/app.jar"]
CMD ["--server.port=0", "--yubi.pricing.evaluation-mode=true"]
