# syntax=docker/dockerfile:1
# Next.js standalone server on 3001. Health: GET /.well-known/jwks.json.

FROM node:26.13.1-trixie-slim AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
ENV NEXT_TELEMETRY_DISABLED=1
RUN npm run build

# distroless/nodejs26-debian13:nonroot (linux/arm64)
FROM gcr.io/distroless/nodejs26-debian13:nonroot@sha256:2d4b3d13f7b84f42b77a0d42c6f2f00040780d95c82652cbf8cb978a2c4a55dc
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 PORT=3001 HOSTNAME=0.0.0.0
COPY --from=build --chown=nonroot:nonroot /app/.next/standalone ./
COPY --from=build --chown=nonroot:nonroot /app/.next/static ./.next/static
EXPOSE 3001
CMD ["server.js"]
