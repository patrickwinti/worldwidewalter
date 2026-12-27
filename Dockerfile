FROM azul/zulu-openjdk-alpine:25
RUN adduser app --disabled-password
USER app
CMD ["java","-jar", "/app/worldwidewalter.jar"]
EXPOSE 8080
COPY backend/target/backend-*.jar /app/worldwidewalter.jar
# Which build this image is: docker inspect --format '{{json .Config.Labels}}' <container>
ARG VERSION=local
ARG REVISION=unknown
LABEL org.opencontainers.image.title="worldwidewalter" \
      org.opencontainers.image.version="$VERSION" \
      org.opencontainers.image.revision="$REVISION" \
      org.opencontainers.image.source="https://github.com/patrickwinti/worldwidewalter"
