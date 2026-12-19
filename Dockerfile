# Stage 1: build the jar with Maven and JDK 21.
# Tests are skipped here: they need a running Postgres, and CI runs them.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q package -DskipTests

# Stage 2: run the jar on a smaller image with only the Java runtime.
FROM eclipse-temurin:21-jre
WORKDIR /app
# *.jar so a new version in pom.xml needs no change here.
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
