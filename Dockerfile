FROM node:24.15.0-bookworm AS frontend-tools
RUN npm install --global npm@12

FROM eclipse-temurin:25-jdk AS build

COPY --from=frontend-tools /usr/local/bin/node /usr/local/bin/node
COPY --from=frontend-tools /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/npm
RUN ln -s ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm

WORKDIR /workspace
COPY . .
ARG BASELINE_VERSION
RUN sed -i 's/\r$//' gradlew && if [ -n "$BASELINE_VERSION" ]; then sh gradlew --no-daemon --configure-on-demand "-Pversion=$BASELINE_VERSION" :central:bootstrap:installDist; else sh gradlew --no-daemon --configure-on-demand :central:bootstrap:installDist; fi

FROM eclipse-temurin:25-jre

WORKDIR /app
COPY --from=build /workspace/central/bootstrap/build/install/central/ /app/
RUN mkdir -p /data && chmod 700 /data && chown 10001:10001 /data

USER 10001:10001

VOLUME ["/data"]
EXPOSE 80 25579

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 CMD ["java", "-cp", "/app/lib/*", "eu.hexasis.baseline.central.HealthCheck"]

ENTRYPOINT ["/app/bin/central"]
CMD ["--host", "0.0.0.0", "--database", "/data/baseline.sqlite"]