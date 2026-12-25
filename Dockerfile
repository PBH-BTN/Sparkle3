FROM docker.io/bellsoft/liberica-runtime-container:jdk-all-25-musl
LABEL maintainer="https://github.com/PBH-BTN/Sparkle"
USER 0
ENV TZ=UTC
WORKDIR /app
COPY build/libs/sparkle-0.0.1-SNAPSHOT.jar /app/sparkle.jar

ENTRYPOINT ["java", "-XX:UseAVX=2", "-XX:+HeapDumpOnOutOfMemoryError", "-XX:+CrashOnOutOfMemoryError", "-XX:HeapDumpPath=/app/data/oom.dump","-XX:+UseCompactObjectHeaders", "-XX:+UseZGC", "-Xms256m", "-XX:SoftMaxHeapSize=640M", "-XX:MaxRAMPercentage=85.0", "-XX:ZUncommitDelay=15","-XX:+UseStringDeduplication", "-XX:-ShrinkHeapInSteps", "-jar","sparkle.jar"]
