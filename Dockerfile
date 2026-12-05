FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

COPY site/.kobweb /app/.kobweb

EXPOSE 80

ENTRYPOINT ["/bin/sh", "-c", "rm -f /app/.kobweb/server/state.yaml && exec java -Dkobweb.server.environment=PROD -Dkobweb.site.layout=FULLSTACK -Dio.ktor.development=false -jar .kobweb/server/server.jar"]
