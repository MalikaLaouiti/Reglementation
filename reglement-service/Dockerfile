# The jar is built on the host first (see README): its Maven cache is reused, so the image needs no download.
FROM eclipse-temurin:21-jre
RUN useradd --system app
USER app
WORKDIR /app
COPY target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
