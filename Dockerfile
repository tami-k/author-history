# Step 1: build. Tests are not run here, they run with ./gradlew test.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src src
RUN --mount=type=cache,target=/root/.gradle ./gradlew bootJar --no-daemon --console=plain

# Step 2: run, with only a JRE and the application.
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /workspace/build/libs/author-history-*.jar app.jar
USER nobody
EXPOSE 8080
# The exec form makes Java the main process, so that it receives the stop signal and can shut down gracefully.
ENTRYPOINT ["java", "-jar", "app.jar"]
