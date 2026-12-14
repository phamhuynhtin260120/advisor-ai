# Build: dung JDK 25 de bien dich ra file jar
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B package -DskipTests

# Chay: chi can JRE 25, image nho hon
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/target/advisor-ai-0.0.1-SNAPSHOT.jar app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:TieredStopAtLevel=1"
CMD ["java", "-jar", "app.jar"]
