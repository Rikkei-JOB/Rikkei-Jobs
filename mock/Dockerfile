FROM node:24-alpine
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force
COPY . .
# Docker copies this private seed into a new named volume only once.
RUN mkdir /campus && echo '[]' > /campus/enrollments.json \
    && chown -R node:node /campus && chmod 700 /campus && chmod 600 /campus/enrollments.json
USER node
EXPOSE 9000
CMD ["node", "server.js"]
