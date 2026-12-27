# syntax=docker/dockerfile:1

FROM --platform=$BUILDPLATFORM node:22-alpine AS kit-builder
WORKDIR /kit
RUN corepack enable && corepack prepare pnpm@11.22.0 --activate
COPY --from=cxl_kit /package.json /pnpm-workspace.yaml /pnpm-lock.yaml /tsconfig.base.json ./
COPY --from=cxl_kit /packages/ai-assistant-core/package.json /packages/ai-assistant-core/tsconfig.json ./packages/ai-assistant-core/
COPY --from=cxl_kit /packages/ai-assistant-core/src ./packages/ai-assistant-core/src
COPY --from=cxl_kit /packages/ai-assistant-vue/package.json /packages/ai-assistant-vue/tsconfig.json ./packages/ai-assistant-vue/
COPY --from=cxl_kit /packages/ai-assistant-vue/src ./packages/ai-assistant-vue/src
COPY --from=cxl_kit /packages/knowledge-bundle-cli/package.json ./packages/knowledge-bundle-cli/package.json
RUN pnpm install --frozen-lockfile \
    && pnpm --filter @cxl-ai/ai-assistant-core run build \
    && pnpm --filter @cxl-ai/ai-assistant-vue run build

FROM --platform=$BUILDPLATFORM node:22-alpine AS builder
WORKDIR /repo/frontend-admin
RUN corepack enable && corepack prepare pnpm@11.22.0 --activate
# frontend-admin/package.json 使用 file:../../cxl-ai-copilot-kit（与本地仓库同级布局一致）
COPY --from=kit-builder /kit/packages/ai-assistant-core/package.json /cxl-ai-copilot-kit/packages/ai-assistant-core/package.json
COPY --from=kit-builder /kit/packages/ai-assistant-core/dist /cxl-ai-copilot-kit/packages/ai-assistant-core/dist
COPY --from=kit-builder /kit/packages/ai-assistant-vue/package.json /cxl-ai-copilot-kit/packages/ai-assistant-vue/package.json
COPY --from=kit-builder /kit/packages/ai-assistant-vue/dist /cxl-ai-copilot-kit/packages/ai-assistant-vue/dist
COPY frontend-admin/package.json frontend-admin/pnpm-lock.yaml frontend-admin/pnpm-workspace.yaml ./
RUN pnpm install --frozen-lockfile

COPY frontend-admin/ ./
ARG VITE_DEMO_MODE=false
ENV VITE_DEMO_MODE=${VITE_DEMO_MODE}
RUN pnpm build

FROM nginx:1.27-alpine AS runtime

COPY deploy/docker/nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=builder /repo/frontend-admin/dist /usr/share/nginx/html

ENV BACKEND_UPSTREAM=erp-backend:8080
EXPOSE 80

HEALTHCHECK --interval=3s --timeout=2s --start-interval=2s --start-period=10s --retries=10 \
    CMD wget -qO- http://127.0.0.1/ >/dev/null 2>&1 || exit 1

STOPSIGNAL SIGQUIT
