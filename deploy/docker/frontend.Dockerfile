# Multi-stage Dockerfile for iam-admin-ui (DEF-060).
# Build from repository root:
#   docker build -f deploy/docker/frontend.Dockerfile -t enterprise-iam/iam-admin-ui:latest .
FROM node:22-alpine AS builder
WORKDIR /app

RUN corepack enable && corepack prepare pnpm@9.15.0 --activate
COPY frontend/iam-admin-ui/package.json frontend/iam-admin-ui/pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile

COPY frontend/iam-admin-ui/ ./
RUN pnpm run build

FROM nginx:1.27-alpine
COPY deploy/docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/dist /usr/share/nginx/html
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
