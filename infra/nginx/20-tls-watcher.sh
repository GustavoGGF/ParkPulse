#!/bin/sh
set -eu

TLS_DIR="/etc/nginx/certs"

fingerprint() {
    for f in "${TLS_DIR}/tls.env" "${TLS_DIR}/tls.crt" "${TLS_DIR}/tls.key"; do
        if [ -r "$f" ]; then
            sha256sum "$f"
        else
            echo "missing:$f"
        fi
    done | sha256sum | awk '{print $1}'
}

(
    LAST_FP="$(fingerprint)"
    while true; do
        sleep 5
        CUR_FP="$(fingerprint)"
        if [ "$CUR_FP" != "$LAST_FP" ]; then
            echo "TLS configuration change detected; reloading Nginx..."
            if /docker-entrypoint.d/10-configure-tls.sh && nginx -t; then
                nginx -s reload || true
                LAST_FP="$CUR_FP"
            else
                echo "ERROR: Invalid TLS configuration; keeping previous Nginx config."
                LAST_FP="$CUR_FP"
            fi
        fi
    done
) &
