# Build first on the dev PC: ./gradlew :server:installDist
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 lelaps && mkdir /data && chown lelaps /data
COPY build/install/server /opt/lelaps
USER lelaps
VOLUME /data
ENV LELAPS_DATA_DIR=/data
EXPOSE 8080
ENTRYPOINT ["/opt/lelaps/bin/server"]
