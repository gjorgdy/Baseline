FROM node:22.22-bookworm AS frontend-tools
RUN npm install --global npm@12

FROM eclipse-temurin:25-jdk AS build

COPY --from=frontend-tools /usr/local/bin/node /usr/local/bin/node
COPY --from=frontend-tools /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/npm
RUN ln -s ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm

WORKDIR /workspace
COPY . .
RUN sed -i 's/\r$//' gradlew && sh gradlew --no-daemon :central:bootstrap:installDist

FROM eclipse-temurin:25-jre

WORKDIR /app
COPY --from=build /workspace/central/bootstrap/build/install/central/ /app/
RUN mkdir -p /data && chmod 700 /data && chown 10001:10001 /data

USER 10001:10001

VOLUME ["/data"]
EXPOSE 25579

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 CMD ["java", "-cp", "/app/lib/*", "eu.hexasis.baseline.central.HealthCheck"]

ENTRYPOINT ["/app/bin/central"]
CMD ["--host", "0.0.0.0", "--port", "25579", "--database", "/data/baseline.sqlite"]