#!/usr/bin/env bash
# Daily backup to S3 (systemd timer travel-vibe-backup.timer): a compressed database dump, and the photos synced
# incrementally. The bucket deletes dumps after 30 days (lifecycle rule).
set -euo pipefail
cd "$(dirname "$0")"
# shellcheck source=/dev/null
source ./settings.env   # TRAVEL_REGION, TRAVEL_BUCKET

stamp=$(date -u +%Y-%m-%dT%H%M%SZ)
docker compose exec -T db pg_dump -U travel -d travel --format=custom \
  | aws s3 cp - "s3://$TRAVEL_BUCKET/backups/db/travel-$stamp.dump" --region "$TRAVEL_REGION" --only-show-errors
photos=$(docker volume inspect travel-vibe_photos-data --format '{{ .Mountpoint }}')
aws s3 sync "$photos" "s3://$TRAVEL_BUCKET/backups/photos/" --region "$TRAVEL_REGION" --only-show-errors
echo "backup $stamp done"
