# syntax=docker/dockerfile:1

# All-in-one image: the Node server runs the API and serves the web app on one port.
# Build from the repository root: docker build -t whateverwishlist .

# The compiled web app is static files, so build it once on the native platform.
FROM --platform=$BUILDPLATFORM node:24-alpine AS web
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --ignore-scripts
COPY frontend/ ./
RUN npx ng build --configuration production

# node_modules are portable: better-sqlite3 and sharp ship prebuilt binaries for all platforms
# and pick the right one at runtime.
FROM --platform=$BUILDPLATFORM node:24-alpine AS api
WORKDIR /app
COPY backend/package.json backend/package-lock.json ./
RUN npm ci --ignore-scripts
COPY backend/tsconfig.json ./
COPY backend/src ./src
RUN npm run build && npm prune --omit=dev --ignore-scripts

FROM node:24-alpine
ENV NODE_ENV=production \
    PORT=8080 \
    DATABASE_FILE=/app/data/wishlist.db \
    UPLOAD_DIR=/app/data/uploads \
    WEB_DIR=/app/web
WORKDIR /app
COPY --from=api /app/package.json ./
COPY --from=api /app/node_modules ./node_modules
COPY --from=api /app/dist ./dist
COPY --from=web /app/www ./web
RUN mkdir -p /app/data && chown node:node /app/data
USER node
VOLUME ["/app/data"]
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:8080/api/health').then(r => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))"
CMD ["node", "dist/index.js"]
