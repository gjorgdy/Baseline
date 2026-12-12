FROM eclipse-temurin:25-jdk AS build

WORKDIR /workspace
COPY . .
RUN sh gradlew --no-daemon :central:installDist

FROM eclipse-temurin:25-jre

WORKDIR /app
COPY --from=build /workspace/central/build/install/central/ /app/
RUN mkdir -p /data && chmod 700 /data && chown 10001:10001 /data

USER 10001:10001

VOLUME ["/data"]
EXPOSE 25579

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 CMD ["java", "-cp", "/app/lib/*", "eu.hexasis.baseline.central.HealthCheck"]

ENTRYPOINT ["/app/bin/central"]
CMD ["--host", "0.0.0.0", "--port", "25579", "--database", "/data/baseline.sqlite"]