# The main app: the React frontend built into the Spring Boot jar, served from one address.
# Build from the repository root: docker build -t recipes-app .

FROM node:24-slim AS frontend
WORKDIR /src/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:25-jdk AS backend
WORKDIR /src/backend
COPY backend/mvnw ./
COPY backend/.mvn .mvn
COPY backend/pom.xml ./
RUN ./mvnw -B -ntp dependency:go-offline
COPY backend/src src
COPY --from=frontend /src/frontend/dist src/main/resources/static
# Tests run in CI before this image is built, so they are skipped here.
RUN ./mvnw -B -ntp package -DskipTests && cp target/recipes-*.jar /app.jar

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 app
COPY --from=backend /app.jar /app/app.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --retries=6 \
  CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8080 && printf 'GET /api/health HTTP/1.0\\r\\n\\r\\n' >&3 && grep -q '\"UP\"' <&3"]
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
