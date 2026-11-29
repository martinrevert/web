FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

COPY site/.kobweb /app/.kobweb

EXPOSE 80

ENTRYPOINT ["java", "-Dkobweb.server.environment=PROD", "-Dkobweb.site.layout=FULLSTACK", "-Dio.ktor.development=false", "-jar", ".kobweb/server/server.jar"]
