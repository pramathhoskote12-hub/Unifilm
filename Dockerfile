# Two stages: build the jar with Maven, then run it on a small Java runtime.

FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -q dependency:go-offline
COPY src src
RUN ./mvnw -q package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/unifilm-*.jar app.jar
# Settings come from environment variables: PORT, DB_URL, DB_USERNAME, DB_PASSWORD, TMDB_TOKEN.
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
