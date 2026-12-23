FROM node:18.20.8-bookworm-slim AS node
FROM maven:3.9.11-eclipse-temurin-17 AS maven
FROM gradle:8.3.0-jdk17
USER root
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/npm
COPY --from=maven /usr/share/maven /usr/share/maven
RUN ln -sf /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
    && ln -sf /usr/local/lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx \
    && ln -sf /usr/share/maven/bin/mvn /usr/local/bin/mvn
USER 1000:1000
WORKDIR /trabajo
