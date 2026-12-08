# syntax=docker/dockerfile:1

# ---------- build stage ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Dependencies are copied and resolved first so the layer is cached while only sources change.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

# ---------- runtime stage ----------
FROM eclipse-temurin:21-jre-alpine

RUN addgroup -S seatlock && adduser -S seatlock -G seatlock
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar
RUN chown -R seatlock:seatlock /app

# Never run the API as root.
USER seatlock

# PORT is read from the environment (application.yml: server.port=${PORT:8080}).
ENV PORT=8080
EXPOSE 8080

# MaxRAMPercentage lets the JVM respect container memory limits instead of the host's.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Djava.security.egd=file:/dev/./urandom", "-jar", "/app/app.jar"]
