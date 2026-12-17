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
USER parkpulse
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
