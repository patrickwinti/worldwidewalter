# Headless JRE: no compiler/JDK tools and no AWT, which the app doesn't need at runtime.
FROM azul/zulu-openjdk-alpine:25-jre-headless
RUN adduser app --disabled-password
USER app
# Size the JVM from the container's memory limit (see deploy/compose.yaml) instead of the
# host's RAM: half of the limit for the heap leaves room for metaspace, code cache and thread
# stacks. SerialGC has the smallest footprint and is plenty for a small in-memory app.
# On OutOfMemoryError the JVM exits so Docker restarts it rather than limping on.
CMD ["java", "-XX:MaxRAMPercentage=50", "-XX:+UseSerialGC", "-Xss512k", "-XX:+ExitOnOutOfMemoryError", \
     "-jar", "/app/worldwidewalter.jar"]
EXPOSE 8080
COPY backend/target/backend-*.jar /app/worldwidewalter.jar
