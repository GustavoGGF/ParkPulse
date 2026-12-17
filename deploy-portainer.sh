#!/usr/bin/env bash
set -euo pipefail

IMAGE_NAME="${IMAGE_NAME:-parkpulse}"
IMAGE_TAG="${1:-latest}"
REMOTE_HOST="${REMOTE_HOST:-administrator@sappp01}"
REMOTE_TMP_DIR="${REMOTE_TMP_DIR:-/tmp}"
USE_SUDO="${USE_SUDO:-false}"

FULL_IMAGE="${IMAGE_NAME}:${IMAGE_TAG}"
TAR_FILE="${IMAGE_NAME}-${IMAGE_TAG}.tar"
DOCKER_CMD="docker"

if [[ "${USE_SUDO}" == "true" ]]; then
    DOCKER_CMD="sudo docker"
fi

cleanup() {
    rm -f "${TAR_FILE}"
}
trap cleanup EXIT

echo "[1/4] Building image ${FULL_IMAGE}..."
docker build -t "${FULL_IMAGE}" .

echo "[2/4] Exporting image to ${TAR_FILE}..."
docker save -o "${TAR_FILE}" "${FULL_IMAGE}"

echo "[3/4] Sending ${TAR_FILE} to ${REMOTE_HOST}:${REMOTE_TMP_DIR}/..."
scp "${TAR_FILE}" "${REMOTE_HOST}:${REMOTE_TMP_DIR}/${TAR_FILE}"

echo "[4/4] Loading image on ${REMOTE_HOST} and cleaning remote temp file..."
ssh "${REMOTE_HOST}" "${DOCKER_CMD} load -i ${REMOTE_TMP_DIR}/${TAR_FILE} && rm -f ${REMOTE_TMP_DIR}/${TAR_FILE}"

echo "Done! Image ${FULL_IMAGE} is loaded on ${REMOTE_HOST} and ready for Portainer."
