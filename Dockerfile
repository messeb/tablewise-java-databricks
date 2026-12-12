# Tablewise service image. Built by wrangler for Cloudflare Containers (linux/amd64) or run locally:
#   docker build -t tablewise . && docker run -p 8080:8080 tablewise
FROM maven:3.10-eclipse-temurin-25 AS build
WORKDIR /src
COPY app/pom.xml .
RUN mvn -q -B dependency:go-offline
COPY app/src ./src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 tablewise && mkdir -p /app/data && chown tablewise /app/data
WORKDIR /app
COPY --from=build /src/target/tablewise.jar /app/tablewise.jar
USER tablewise
ENV TZ=Europe/Berlin \
    TABLEWISE_TIMEZONE=Europe/Berlin \
    PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/tablewise.jar"]
