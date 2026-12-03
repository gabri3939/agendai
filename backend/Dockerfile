# syntax=docker/dockerfile:1
# ---------- build ----------
FROM eclipse-temurin:24-jdk-noble AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package \
 && cp target/agendai-backend-*.jar /src/app.jar

# ---------- runtime ----------
# Somente o JRE (sem compilador nem Maven) e usuário sem privilégios.
FROM eclipse-temurin:24-jre-noble
RUN groupadd --system --gid 10001 agendai \
 && useradd --system --uid 10001 --gid agendai --no-create-home --shell /usr/sbin/nologin agendai
WORKDIR /app
COPY --from=build --chown=agendai:agendai /src/app.jar app.jar
USER 10001:10001
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/urandom"
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080 && printf "GET /actuator/health HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3 && grep -q "\"UP\"" <&3'
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
