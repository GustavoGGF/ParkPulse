FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S parkpulse && adduser -S parkpulse -G parkpulse
COPY --from=build /workspace/target/*.jar app.jar
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
RUN chmod +x /app/docker-entrypoint.sh \
    && mkdir -p /etc/parkpulse/tls \
    && chown parkpulse:parkpulse /etc/parkpulse/tls
USER parkpulse
EXPOSE 8080
ENTRYPOINT ["/app/docker-entrypoint.sh"]
