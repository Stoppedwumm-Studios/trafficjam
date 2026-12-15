# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY shared/src/main/java/ shared/
COPY server/src/main/java/ server/
COPY agent/src/main/java/ agent/
COPY admin/src/main/java/ admin/
# Production sources currently use only the JDK; no Gradle download needed.
RUN mkdir -p /classes && find shared server agent admin -name '*.java' -print > /tmp/sources \
    && javac --release 21 -d /classes @/tmp/sources

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /classes /app/classes
USER 10001:10001
ENTRYPOINT ["java", "-cp", "/app/classes"]
CMD ["net.stoppedwumm.trfj.Server"]
