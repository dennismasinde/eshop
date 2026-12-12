# syntax=docker/dockerfile:1

# ---------- build ----------
FROM eclipse-temurin:25-jdk AS build
ENV HOME=/app
WORKDIR /app
COPY . /app

# mvnw can arrive without its execute bit or with Windows line endings; fix both
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw

# Tests run in CI / locally (./mvnw test); the image build only packages.
# The Vaadin production frontend bundle is built by the vaadin-maven-plugin during "package".
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -Dmaven.repo.local=/root/.m2/repository clean package -DskipTests

# Split the jar into layers so dependencies get their own (rarely changing) image layer
RUN cp target/*.jar application.jar && \
    java -Djarmode=tools -jar application.jar extract --layers --destination extracted

# ---------- runtime ----------
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app

# All state (H2 database + uploaded product images) lives in /data. Mount a volume there.
# Created and owned by "app" BEFORE the volume is declared, so a fresh named volume inherits that ownership.
RUN mkdir -p /data && chown app:app /data
ENV DB_URL=jdbc:h2:file:/data/eshopdb \
    SHOP_IMAGES_DIRECTORY=/data/product-images
VOLUME /data

USER app
WORKDIR /application
COPY --from=build /app/extracted/dependencies/ ./
COPY --from=build /app/extracted/spring-boot-loader/ ./
COPY --from=build /app/extracted/snapshot-dependencies/ ./
COPY --from=build /app/extracted/application/ ./

EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health | grep -q '"status":"UP"' || exit 1

# Let the heap use 75% of the container's memory limit, instead of the default 25%
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "application.jar", "--spring.profiles.active=prod"]
