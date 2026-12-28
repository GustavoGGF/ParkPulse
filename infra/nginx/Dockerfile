FROM nginx:1.27-alpine
RUN apk add --no-cache inotify-tools
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY upstream.inc /etc/nginx/conf.d/upstream.inc
COPY 10-configure-tls.sh /docker-entrypoint.d/10-configure-tls.sh
COPY 20-tls-watcher.sh /docker-entrypoint.d/20-tls-watcher.sh
RUN chmod +x /docker-entrypoint.d/10-configure-tls.sh /docker-entrypoint.d/20-tls-watcher.sh
