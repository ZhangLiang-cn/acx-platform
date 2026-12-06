FROM node:22-bookworm-slim AS web
WORKDIR /web
COPY web/package.json ./
RUN npm install --no-audit --no-fund
COPY web/ ./
RUN npm run build
RUN npm test

FROM maven:3.9-eclipse-temurin-25 AS build
RUN apt-get update && apt-get install -y --no-install-recommends fonts-wqy-zenhei fontconfig && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY pom.xml .
# Stable dependency layer is reusable across source-only changes.
COPY scripts/maven-verify-with-retry.sh /usr/local/bin/acx-maven
RUN sh /usr/local/bin/acx-maven dependency:go-offline
COPY src ./src
COPY --from=web /web/dist/ ./src/main/resources/static/
RUN sh /usr/local/bin/acx-maven clean verify

FROM eclipse-temurin:25-jre-noble
RUN apt-get update && apt-get install -y --no-install-recommends fonts-wqy-zenhei fontconfig python3 python3-venv && rm -rf /var/lib/apt/lists/*
COPY runtime/requirements.txt /tmp/acx-requirements.txt
RUN python3 -m venv /opt/acx-python && /opt/acx-python/bin/pip install --no-cache-dir -r /tmp/acx-requirements.txt && rm /tmp/acx-requirements.txt
COPY runtime/acx_graph/ /opt/acx-runtime/acx_graph/
ENV ACX_COGNITIVE_ENGINE=langgraph
WORKDIR /app
RUN groupadd --system acx && useradd --system --gid acx acx
COPY --from=build /app/target/acx-platform-0.1.0-SNAPSHOT.jar app.jar
USER acx
EXPOSE 18790
ENTRYPOINT ["java","-jar","app.jar"]
