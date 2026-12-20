#!/usr/bin/env bash
# One-time setup of the EC2 instance (Amazon Linux 2023, ARM), run as root through SSM Run Command:
#   bootstrap.sh <region> <ECR repository URI> <S3 bucket>
# Installs Docker + Compose, the ECR credential helper (pulls with the instance role, no stored token), a 2 GB swap
# file, automatic security updates and the daily backup timer. Safe to run again.
set -euo pipefail
REGION="${1:?region}"; REPOSITORY="${2:?repository}"; BUCKET="${3:?bucket}"
DIR=/opt/travel-vibe
COMPOSE_VERSION=v5.8.1
COMPOSE_SHA256=e169103deb35aa6633a78eca0a2a0658275d573dd689a33c839c71badfa00cce   # docker-compose-linux-aarch64

dnf install -y -q docker amazon-ecr-credential-helper dnf-automatic

plugin=/usr/local/lib/docker/cli-plugins/docker-compose
if ! docker compose version 2>/dev/null | grep -q "${COMPOSE_VERSION#v}"; then
  mkdir -p "$(dirname "$plugin")"
  curl -fsSL -o /tmp/docker-compose \
    "https://github.com/docker/compose/releases/download/$COMPOSE_VERSION/docker-compose-linux-aarch64"
  echo "$COMPOSE_SHA256  /tmp/docker-compose" | sha256sum -c -
  install -m 755 /tmp/docker-compose "$plugin"
  rm -f /tmp/docker-compose
fi
systemctl enable --now docker

mkdir -p /root/.docker
echo '{"credsStore":"ecr-login"}' > /root/.docker/config.json

if ! swapon --show=NAME --noheadings | grep -q /swapfile; then
  [ -f /swapfile ] || dd if=/dev/zero of=/swapfile bs=1M count=2048 status=none
  chmod 600 /swapfile && mkswap /swapfile > /dev/null && swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap defaults 0 0' >> /etc/fstab
fi

sed -i 's/^upgrade_type.*/upgrade_type = security/; s/^apply_updates.*/apply_updates = yes/' /etc/dnf/automatic.conf
systemctl enable --now dnf-automatic.timer

mkdir -p "$DIR" && chmod 700 "$DIR"
printf 'TRAVEL_REGION=%s\nTRAVEL_REPOSITORY=%s\nTRAVEL_BUCKET=%s\n' "$REGION" "$REPOSITORY" "$BUCKET" > "$DIR/settings.env"

cat > /etc/systemd/system/travel-vibe-backup.service <<UNIT
[Unit]
Description=Travel Vibe backup to S3
After=docker.service
[Service]
Type=oneshot
ExecStart=$DIR/backup.sh
UNIT
cat > /etc/systemd/system/travel-vibe-backup.timer <<UNIT
[Unit]
Description=Daily Travel Vibe backup
[Timer]
OnCalendar=*-*-* 06:30:00 UTC
RandomizedDelaySec=15m
Persistent=true
[Install]
WantedBy=timers.target
UNIT
systemctl daemon-reload
systemctl enable --now travel-vibe-backup.timer
echo "bootstrap done: $(docker --version), $(docker compose version)"
