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

ENTRYPOINT ["/app/bin/central"]
CMD ["--host", "0.0.0.0", "--port", "25579", "--database", "/data/baseline.sqlite"]