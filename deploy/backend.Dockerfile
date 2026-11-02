# Backend imajı. docker-compose.yml bunu proje kökünden (bir üst klasör) derler.
# 1) Derleme: Maven ile jar üretilir (testler canlıya çıkmadan önce bilgisayarda çalıştırılır).
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
# Windows'ta CRLF ile kaydedilmiş olabilir
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package

# 2) Çalıştırma: sadece JRE + jar, root olmayan kullanıcıyla
FROM eclipse-temurin:17-jre
ENV TZ=Europe/Istanbul
RUN groupadd --system app && useradd --system --gid app --home /app app \
    && mkdir -p /app/uploads && chown -R app:app /app
WORKDIR /app
COPY --from=build /src/target/*.jar /app/app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
