FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN sh mvnw -B dependency:go-offline
COPY src src
RUN sh mvnw -B -DskipTests package

FROM eclipse-temurin:25-jre-noble
WORKDIR /app
RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 python3-venv libgl1 libglib2.0-0 \
    && rm -rf /var/lib/apt/lists/*
COPY page-matching/v6/requirements.txt page-matching/v6/requirements.txt
RUN python3 -m venv /opt/v6 \
    && /opt/v6/bin/pip install --no-cache-dir -r page-matching/v6/requirements.txt
COPY page-matching/*.py page-matching/
RUN /opt/v6/bin/python page-matching/spread_v6_dev.py --help
COPY --from=build /build/target/lms-*.jar app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError"
ENV APP_DEV_V6_PYTHON=/opt/v6/bin/python
ENV SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=4 \
    SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE=0 \
    OPENBLAS_NUM_THREADS=1 \
    OMP_NUM_THREADS=1
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
