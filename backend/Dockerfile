FROM anchore/grype:v0.124.0@sha256:4a04a5aa499cf7b31034a7a64adc098d642ab35b76535db878503dfacf8e9a77 AS grype
FROM anchore/syft:v1.38.2 AS syft
FROM ghcr.io/sigstore/cosign/cosign:v2.6.1 AS cosign
FROM openpolicyagent/opa:1.11.0-static AS opa

FROM gradle:8.3.0-jdk17 AS build
WORKDIR /app
COPY . .
RUN --mount=type=cache,target=/home/gradle/.gradle,sharing=locked gradle --no-daemon bootWar

FROM eclipse-temurin:17.0.17_10-jre-jammy
COPY --from=grype /grype /usr/local/bin/grype
COPY --from=syft /syft /usr/local/bin/syft
COPY --from=cosign /ko-app/cosign /usr/local/bin/cosign
COPY --from=opa /opa /usr/local/bin/opa
RUN groupadd --gid 10001 verificador && useradd --uid 10001 --gid 10001 --create-home verificador \
    && mkdir -p /app/data && chown 10001:10001 /app/data
WORKDIR /app
COPY --from=build /app/build/libs/verificador-artefactos.war app.war
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.war"]
