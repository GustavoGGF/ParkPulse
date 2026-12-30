FROM nginx:1.27-alpine
RUN apk add --no-cache inotify-tools libcap \
    && setcap 'cap_net_bind_service=+ep' /usr/sbin/nginx \
    && sed -i -E 's|pid[[:space:]]+/[^;]*nginx\.pid;|pid /tmp/nginx.pid;|g' /etc/nginx/nginx.conf \
    && sed -i '/^user /d' /etc/nginx/nginx.conf \
    && mkdir -p /etc/nginx/certs \
    && chown -R nginx:nginx /etc/nginx/conf.d /var/cache/nginx /var/log/nginx /var/run /etc/nginx/certs
COPY --chown=nginx:nginx nginx.conf /etc/nginx/conf.d/default.conf
COPY --chown=nginx:nginx upstream.inc /etc/nginx/conf.d/upstream.inc
COPY --chown=nginx:nginx 10-configure-tls.sh /docker-entrypoint.d/10-configure-tls.sh
COPY --chown=nginx:nginx 20-tls-watcher.sh /docker-entrypoint.d/20-tls-watcher.sh
RUN chmod +x /docker-entrypoint.d/10-configure-tls.sh /docker-entrypoint.d/20-tls-watcher.sh
USER nginx
