# The web build of the app, served by Caddy together with the API on one address.
# Built on the server by deploy/compose.prod.yaml; EXPO_PUBLIC_API_URL is the public address.
FROM node:22-bookworm-slim AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm install --no-audit --no-fund
COPY . .
ARG EXPO_PUBLIC_API_URL
ENV EXPO_PUBLIC_API_URL=${EXPO_PUBLIC_API_URL}
RUN test -n "$EXPO_PUBLIC_API_URL" || (echo "Set EXPO_PUBLIC_API_URL, e.g. https://hawks.example.org" >&2; exit 1)
RUN npx expo export --platform web

FROM caddy:2-alpine
COPY --from=build /app/dist /srv/web
