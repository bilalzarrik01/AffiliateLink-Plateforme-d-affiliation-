# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp dependency:go-offline
COPY src/main ./src/main
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -Dmaven.test.skip=true package && cp target/affiliatelink-*.jar /app.jar

FROM eclipse-temurin:17-jre-alpine
RUN apk add --no-cache curl && addgroup -S -g 10001 affiliate \
    && adduser -S -D -H -u 10001 -G affiliate affiliate
WORKDIR /app
COPY --from=build /app.jar app.jar
USER 10001:10001
EXPOSE 8080 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
