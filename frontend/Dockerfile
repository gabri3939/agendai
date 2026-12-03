# syntax=docker/dockerfile:1
# ---------- build ----------
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# Identificação do controlador nas políticas (razão social e CNPJ). Opcional.
ARG VITE_LEGAL_CONTROLLER=""
ENV VITE_LEGAL_CONTROLLER=$VITE_LEGAL_CONTROLLER
RUN npm run build

# ---------- runtime ----------
# Nginx sem privilégios de root (porta 8080).
FROM nginxinc/nginx-unprivileged:1.29-alpine
# Correções de segurança do Alpine publicadas depois da imagem base.
USER root
RUN apk upgrade --no-cache
COPY nginx/default.conf /etc/nginx/conf.d/default.conf
COPY nginx/security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /app/dist /usr/share/nginx/html
# A imagem base já usa o usuário nginx (uid 101); declarado aqui para não depender disso.
USER 101
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --retries=5 CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
