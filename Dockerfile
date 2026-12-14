# Move Order Tracker: a JRE and one jar (two Maven modules: move-order-domain, move-order-app). Build with
#   docker build -t move-order-tracker:local .
# Nothing here is a secret: the database, the provider and the JWT secret come from -e at docker run.

# ---- build: Maven compiles and packages; the tests already ran in GitHub Actions (mvn verify)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY move-order-domain/pom.xml move-order-domain/
COPY move-order-app/pom.xml move-order-app/
COPY move-order-domain/src move-order-domain/src
COPY move-order-app/src move-order-app/src
RUN mvn -B -ntp -DskipTests -pl move-order-app -am package

# ---- run: no Maven, no source, no password; a system user, not root
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN useradd --system --uid 10001 app
COPY --from=build /src/move-order-app/target/*.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
