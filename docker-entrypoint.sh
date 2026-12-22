#!/bin/sh
set -e

CERTS_DIR="/app/certs"
DEFAULT_CACERTS="/opt/java/openjdk/lib/security/cacerts"
CUSTOM_CACERTS="/tmp/parkpulse-cacerts"
STORE_PASS="changeit"

has_custom_certs=0
if [ -d "$CERTS_DIR" ]; then
    for cert in "$CERTS_DIR"/*.crt "$CERTS_DIR"/*.pem; do
        if [ -f "$cert" ]; then
            if [ "$has_custom_certs" -eq 0 ]; then
                cp "$DEFAULT_CACERTS" "$CUSTOM_CACERTS"
                chmod 644 "$CUSTOM_CACERTS"
                has_custom_certs=1
                idx=1
            fi
            alias="parkpulse-custom-${idx}"
            echo "Importing custom certificate into JVM truststore: $cert (alias: $alias)"
            keytool -importcert -noprompt -trustcacerts \
                -keystore "$CUSTOM_CACERTS" \
                -storepass "$STORE_PASS" \
                -alias "$alias" \
                -file "$cert"
            idx=$((idx + 1))
        fi
    done
fi

if [ "$has_custom_certs" -eq 1 ]; then
    exec java \
        -Djavax.net.ssl.trustStore="$CUSTOM_CACERTS" \
        -Djavax.net.ssl.trustStorePassword="$STORE_PASS" \
        -jar /app/app.jar "$@"
fi

exec java -jar /app/app.jar "$@"
