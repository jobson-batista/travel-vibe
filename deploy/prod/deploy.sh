#!/usr/bin/env bash
# Deploys one image tag on this instance. Run as root by SSM Run Command (from the Deploy workflow):
#   deploy.sh <image tag>
# Reads the database password from SSM Parameter Store into .env (mode 600), pulls the image from ECR through the
# instance role (no stored token), restarts the stack and waits for the app to be healthy. On failure it goes back
# to the previous tag and exits with an error, so the workflow fails.
set -euo pipefail
cd "$(dirname "$0")"

TAG="${1:?usage: deploy.sh <image tag>}"
[[ "$TAG" =~ ^[0-9a-f]{7,40}$ ]] || { echo "invalid tag: $TAG" >&2; exit 1; }
# shellcheck source=/dev/null
source ./settings.env   # TRAVEL_REGION, TRAVEL_REPOSITORY (written by bootstrap.sh)

umask 077
previous=$(cat current-tag 2>/dev/null || true)

# .env holds the image being run and the secrets (from SSM Parameter Store); every compose command reads it.
param() {
  aws ssm get-parameter --region "$TRAVEL_REGION" --name "$1" --with-decryption --query Parameter.Value --output text
}

# Optional parameter: empty when it does not exist yet (notifications stay off until it is created).
optional_param() {
  param "$1" 2>/dev/null || true
}

write_env() {
  local password push_public push_private ors_key
  password=$(param /travel-vibe/db-password)
  push_public=$(optional_param /travel-vibe/push-public-key)
  push_private=$(optional_param /travel-vibe/push-private-key)
  ors_key=$(optional_param /travel-vibe/ors-api-key)
  printf 'TRAVEL_IMAGE=%s:%s\nTRAVEL_DB_PASSWORD=%s\nTRAVEL_PUSH_PUBLIC_KEY=%s\nTRAVEL_PUSH_PRIVATE_KEY=%s\nTRAVEL_ORS_API_KEY=%s\n' \
    "$TRAVEL_REPOSITORY" "$1" "$password" "$push_public" "$push_private" "$ors_key" > .env
}

up() {
  write_env "$1"
  docker compose pull --quiet app && docker compose up -d --remove-orphans --wait --wait-timeout 180
}

if up "$TAG"; then
  echo "$TAG" > current-tag
  docker image prune -af --filter "until=168h" > /dev/null
  echo "deployed $TAG"
else
  echo "deploy of $TAG failed" >&2
  docker compose logs --tail 80 app >&2 || true
  if [ -n "$previous" ]; then
    echo "going back to $previous" >&2
    up "$previous" || true
  fi
  exit 1
fi
