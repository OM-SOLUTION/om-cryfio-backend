FROM eclipse-temurin:21-jdk AS build

WORKDIR /workspace

COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw
RUN ./mvnw -B dependency:go-offline

COPY src ./src

RUN ./mvnw -B -DskipTests package


FROM eclipse-temurin:21-jre AS runtime

RUN groupadd --system omcryfio && useradd --system --gid omcryfio --no-create-home omcryfio

WORKDIR /app

COPY --from=build /workspace/target/*.jar app.jar

USER omcryfio

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]