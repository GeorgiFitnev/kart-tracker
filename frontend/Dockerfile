FROM node:22-alpine AS build
WORKDIR /workspace

COPY frontend/package*.json ./frontend/
WORKDIR /workspace/frontend
RUN npm install

WORKDIR /workspace
COPY frontend ./frontend
COPY services/strategy/src/strategyEngine.js ./services/strategy/src/strategyEngine.js
COPY services/strategy/src/weather.js ./services/strategy/src/weather.js
WORKDIR /workspace/frontend
RUN npm run build

FROM nginx:stable-alpine
COPY --from=build /workspace/frontend/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/frontend/dist /usr/share/nginx/html

EXPOSE 80
