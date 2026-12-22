# NT-09: image chạy web Next.js trên server (build context: web/).
# NEXT_PUBLIC_* được nhúng vào mã lúc build, nên đổi tên miền thì phải build lại image.
FROM node:24-alpine AS deps
WORKDIR /app
COPY package.json package-lock.json ./
# --ignore-scripts: bỏ hook husky (không có .git trong image).
RUN npm ci --ignore-scripts

FROM node:24-alpine AS build
WORKDIR /app
ARG NEXT_PUBLIC_API_URL
ARG NEXT_PUBLIC_LMS_LOGIN_URL=
ARG NEXT_PUBLIC_LMS_MOCK=false
ENV NEXT_PUBLIC_API_URL=$NEXT_PUBLIC_API_URL \
    NEXT_PUBLIC_LMS_LOGIN_URL=$NEXT_PUBLIC_LMS_LOGIN_URL \
    NEXT_PUBLIC_LMS_MOCK=$NEXT_PUBLIC_LMS_MOCK \
    NEXT_TELEMETRY_DISABLED=1
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN test -n "$NEXT_PUBLIC_API_URL" || (echo "Thiếu build arg NEXT_PUBLIC_API_URL" && exit 1)
RUN npm run build

FROM node:24-alpine
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0
COPY --from=build --chown=node:node /app/.next/standalone ./
COPY --from=build --chown=node:node /app/.next/static ./.next/static
COPY --from=build --chown=node:node /app/public ./public
USER node
EXPOSE 3000
HEALTHCHECK --interval=15s --timeout=5s --start-period=20s --retries=5 \
  CMD wget -q -O /dev/null http://127.0.0.1:3000/ || exit 1
CMD ["node", "server.js"]
