#!/bin/sh
set -eu

TLS_DIR="/etc/nginx/certs"
if [ -r "${TLS_DIR}/tls.env" ]; then
    # shellcheck disable=SC1090
    . "${TLS_DIR}/tls.env"
fi

TLS_ENABLED="${PARKPULSE_TLS_ENABLED:-true}"
CERT_FILE="${PARKPULSE_TLS_CERT_FILE:-${TLS_DIR}/tls.crt}"
KEY_FILE="${PARKPULSE_TLS_KEY_FILE:-${TLS_DIR}/tls.key}"
TLS_REDIRECT="${PARKPULSE_TLS_REDIRECT:-false}"
HTTPS_PORT="${PARKPULSE_HTTPS_PUBLIC_PORT:-}"

cat > /etc/nginx/conf.d/proxy-common.inc <<'EOF'
proxy_pass $parkpulse_upstream;
proxy_http_version 1.1;
proxy_set_header Host $http_host;
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
proxy_set_header X-Forwarded-Proto $forwarded_proto;
proxy_set_header X-Forwarded-Host $http_host;
proxy_read_timeout 120s;
proxy_next_upstream error timeout http_502 http_503 http_504;
EOF

write_http_proxy() {
    cat > /etc/nginx/conf.d/http-redirect.inc <<'EOF'
location / {
    set $forwarded_proto $scheme;
    include /etc/nginx/conf.d/proxy-common.inc;
}
EOF
}

if [ "$TLS_ENABLED" = "true" ] && [ -r "$CERT_FILE" ] && [ -r "$KEY_FILE" ]; then
    echo "TLS enabled: using certificate ${CERT_FILE}"
    cat > /etc/nginx/conf.d/tls.conf <<EOF
server {
    listen 443 ssl;
    http2 on;
    server_name _;

    ssl_certificate ${CERT_FILE};
    ssl_certificate_key ${KEY_FILE};
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_ciphers HIGH:!aNULL:!MD5;
    ssl_prefer_server_ciphers on;
    ssl_session_cache shared:SSL:10m;
    ssl_session_timeout 10m;

    resolver 127.0.0.11 valid=5s ipv6=off;
    include /etc/nginx/conf.d/upstream.inc;

    location = /nginx-health {
        access_log off;
        add_header Content-Type text/plain;
        return 200 "ok\n";
    }

    location / {
        set \$forwarded_proto https;
        include /etc/nginx/conf.d/proxy-common.inc;
    }
}
EOF

    if [ "$TLS_REDIRECT" = "true" ]; then
        if [ -n "$HTTPS_PORT" ] && [ "$HTTPS_PORT" != "443" ]; then
            REDIRECT_TARGET="https://\$host:${HTTPS_PORT}\$request_uri"
        else
            REDIRECT_TARGET="https://\$host\$request_uri"
        fi

        echo "TLS redirect enabled: HTTP -> ${REDIRECT_TARGET}"
        cat > /etc/nginx/conf.d/http-redirect.inc <<EOF
location = /actuator/health {
    set \$forwarded_proto \$scheme;
    include /etc/nginx/conf.d/proxy-common.inc;
}

location / {
    return 301 ${REDIRECT_TARGET};
}
EOF
    else
        write_http_proxy
    fi
else
    echo "TLS disabled (enabled=${TLS_ENABLED}, cert=${CERT_FILE}, key=${KEY_FILE}). Serving HTTP only."
    rm -f /etc/nginx/conf.d/tls.conf
    write_http_proxy
fi
