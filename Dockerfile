# Stage 1: Build the Maven application
FROM maven:3.8.8-eclipse-temurin-17 AS build
WORKDIR /app
COPY backend/pom.xml ./backend/
COPY backend/src ./backend/src
WORKDIR /app/backend
RUN mvn clean package -DskipTests

# Stage 2: Create the runtime image
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# Copy the compiled shaded JAR from the build stage
COPY --from=build /app/backend/target/chat-backend-1.0.0.jar app.jar

# Copy seed database file to the container root
COPY chatdb.json ./chatdb.json

# Run application
ENTRYPOINT ["java", "-jar", "app.jar"]
