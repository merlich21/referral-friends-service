# Стадия сборки
# FROM eclipse-temurin:17-jdk-jammy AS build
FROM eclipse-temurin:17-jdk-alpine AS build
RUN apk add --no-cache bash
WORKDIR /app
COPY .mvn ./.mvn
COPY mvnw mvnw.cmd pom.xml .
RUN chmod +x mvnw
RUN ./mvnw dependency:resolve -DskipTests -B
COPY src ./src
RUN ./mvnw package -DskipTests -B

# Стадия выполнения
FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S java && adduser -S java -G java
USER java
WORKDIR /opt/java
COPY --from=build /app/target/ReferralFriendsService-1.0.0.jar ReferralFriendsService.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "ReferralFriendsService.jar"]
