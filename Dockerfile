FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -Dmaven.test.skip=true

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/arquiterua.jar app.jar
VOLUME /data
# The service to run is the first argument: roof | house | excess | triagem | logger | operational | simulator
ENTRYPOINT ["java", "-jar", "app.jar"]
