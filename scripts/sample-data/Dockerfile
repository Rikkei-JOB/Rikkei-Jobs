FROM node:24-alpine@sha256:deb5d6677935319519001805859a80efb24b45a7e9e291f574809f3b938eba6f AS deps
WORKDIR /tool
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --ignore-scripts --no-audit --no-fund

FROM postgres:16-alpine@sha256:81e77a4833487b8132fe4b00bedd39dc3f74b8641e387f19312a48f7de218c2e
ARG REVISION
LABEL org.opencontainers.image.revision=$REVISION
WORKDIR /tool
COPY --from=deps /usr/local/bin/node /usr/local/bin/node
COPY --from=deps /tool/node_modules ./node_modules
COPY src ./src
COPY sql ./sql
COPY scripts/snapshot.sh ./scripts/
COPY ops/backup.sh ./ops/
USER 10001:10001
RUN node -v && pg_dump -V
ENTRYPOINT ["node", "src/shared-tool.mjs"]
CMD []
