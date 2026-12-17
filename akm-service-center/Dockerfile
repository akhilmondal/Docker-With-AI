# syntax=docker/dockerfile:1
# Lesson 3: multi-stage + dependency caching + layered jar + non-root

# ---------- Stage 1: build ----------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# 1) Sirf build descriptors. Yeh layer tabhi rebuild hogi jab pom.xml badlega
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

# 2) Ab source. Code change pe sirf yahan se neeche rebuild
COPY src src
RUN ./mvnw -B -q package -DskipTests \
 && mv target/*.jar app.jar \
 && java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# ---------- Stage 2: runtime ----------
FROM eclipse-temurin:21-jre-noble
RUN groupadd --system akm && useradd --system --gid akm --no-create-home akm
WORKDIR /app

# Kam badalne wali layer pehle, zyada badalne wali baad mein
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER akm
EXPOSE 8082
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["java", "-jar", "app.jar"]
