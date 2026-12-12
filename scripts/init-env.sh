#!/usr/bin/env bash
# Creates .env from .env.example with freshly generated random secrets.
# Refuses to overwrite an existing .env.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -f .env ]]; then
  echo ".env already exists; leaving it unchanged." >&2
  exit 0
fi

rand() { openssl rand -base64 "$1" | tr -d '\n/+=' | cut -c1-"$2"; }

sed -e "s|^DB_OWNER_PASSWORD=.*|DB_OWNER_PASSWORD=$(rand 32 32)|" \
    -e "s|^DB_APP_PASSWORD=.*|DB_APP_PASSWORD=$(rand 32 32)|" \
    -e "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')|" \
    .env.example > .env
chmod 600 .env
echo "Created .env with random secrets (mode 600)."
