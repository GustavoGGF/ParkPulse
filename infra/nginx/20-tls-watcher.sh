#!/bin/sh
set -eu

TLS_DIR="/etc/nginx/certs"
mkdir -p "${TLS_DIR}" 2>/dev/null || true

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
        if command -v inotifywait >/dev/null 2>&1 && [ -d "${TLS_DIR}" ]; then
            inotifywait -q -e close_write,moved_to,delete,create "${TLS_DIR}" >/dev/null 2>&1 || sleep 5
        else
            sleep 5
        fi
        CUR_FP="$(fingerprint)"
        if [ "$CUR_FP" != "$LAST_FP" ]; then
            echo "TLS configuration change detected; reloading Nginx..."
            if /docker-entrypoint.d/10-configure-tls.sh && nginx -t; then
                nginx -s reload || true
            else
                echo "ERROR: Invalid TLS configuration; keeping previous Nginx config."
            fi
            LAST_FP="$CUR_FP"
        fi
    done
) &
