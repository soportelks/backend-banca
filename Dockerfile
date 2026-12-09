FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn clean package -DskipTests -B

FROM eclipse-temurin:17-jre
ENV TZ=America/Mexico_City

ARG APP_UID=10001
ARG APP_GID=10001

RUN groupadd --gid ${APP_GID} --system appgroup \
    && useradd --uid ${APP_UID} --gid ${APP_GID} --system --no-create-home --shell /usr/sbin/nologin appuser \
    && mkdir -p /app /app/tmp \
    && chown root:appgroup /app \
    && chmod 0550 /app \
    && chown ${APP_UID}:${APP_GID} /app/tmp \
    && chmod 0700 /app/tmp

WORKDIR /app
COPY --from=build --chown=root:appgroup --chmod=0440 /build/target/ms-onboarding-0.0.1-SNAPSHOT.jar /app/app.jar

USER 10001:10001
EXPOSE 9080
ENTRYPOINT ["java", "-Djava.io.tmpdir=/app/tmp", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
