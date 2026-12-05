# Move Order Tracker: a JRE and one jar. Build with
#   docker build -t move-order-tracker:local .
# Nothing here is a secret: the database, the provider and the JWT secret come from -e at docker run.

# ---- build: Maven compiles and packages; the tests already ran in GitHub Actions (mvn verify)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
RUN mvn -B -ntp -DskipTests package

# ---- run: no Maven, no source, no password; a system user, not root
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN useradd --system --uid 10001 app
COPY --from=build /src/target/*.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
