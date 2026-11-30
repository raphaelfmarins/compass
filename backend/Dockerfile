# syntax=docker/dockerfile:1
# One image for the api and the Temporal workers (SPRING_PROFILES_ACTIVE=worker). Health: GET /actuator/health on 8080.

FROM eclipse-temurin:25.0.5.1_2-jdk-noble AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon dependencies > /dev/null
COPY src src
# config/customers from the repository root (named build context `customers`), packaged by processResources.
COPY --from=customers . /config/customers
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar \
    && java -Djarmode=tools -jar build/libs/compass-backend-*.jar extract --layers --destination /layers \
    && mv /layers/application/compass-backend-*.jar /layers/application/app.jar

# distroless/java25-debian13:nonroot (linux/arm64)
FROM gcr.io/distroless/java25-debian13:nonroot@sha256:c753ab8729d353ba28d4cf8cc77d688e91bc2c90d71bd670033ffa9143a1168d
WORKDIR /app
# Least to most frequently changed, so dependency layers stay cached between releases.
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "--enable-native-access=ALL-UNNAMED", "-jar", "/app/app.jar"]
