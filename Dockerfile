# OUDDA — Java 21 (Spring Boot) on Render (Docker)
# Render has no native Java runtime, so the service builds and runs from this Dockerfile.
# Stage 1: build the JAR with Maven + Temurin JDK 21
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn clean package -DskipTests

# Stage 2: run with Temurin JRE 21 (Render sets $PORT; the app reads it via server.port=${PORT:8080})
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/oudda-1.0.0-SNAPSHOT.jar app.jar
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
