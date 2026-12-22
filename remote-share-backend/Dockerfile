FROM node:20-alpine

WORKDIR /app
COPY package.json server.js ./

ENV NODE_ENV=production
ENV PORT=8788
ENV STORAGE_DIR=/data/storage
ENV META_FILE=/data/meta/sessions.json
ENV MAX_TTL_HOURS=8

RUN mkdir -p /data/storage /data/meta && chown -R node:node /data /app
USER node

EXPOSE 8788
VOLUME ["/data"]

HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:' + (process.env.PORT || 8788) + '/healthz').then(r => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))"

CMD ["node", "server.js"]
