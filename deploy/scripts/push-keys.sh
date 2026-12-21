#!/usr/bin/env bash
# Creates a VAPID key pair for notifications (Web Push) and prints it as the two TRAVEL_PUSH_* variables.
# The private key is a secret: put it in .env (local) or SSM Parameter Store (production), never in Git.
# Changing the keys later turns notifications off on every device until each one turns them on again.
set -euo pipefail
pem=$(openssl ecparam -name prime256v1 -genkey -noout 2>/dev/null)
der=$(printf '%s\n' "$pem" | openssl ec -outform DER 2>/dev/null | od -An -v -tx1 | tr -d ' \n')
# SEC1 DER: the 32-byte private key follows "0420"; the 65-byte public point follows "034200".
private_hex=${der:14:64}
public_hex=${der#*034200}
b64url() { xxd -r -p | openssl base64 -A | tr '+/' '-_' | tr -d '='; }
printf 'TRAVEL_PUSH_PUBLIC_KEY=%s\n' "$(printf '%s' "$public_hex" | b64url)"
printf 'TRAVEL_PUSH_PRIVATE_KEY=%s\n' "$(printf '%s' "$private_hex" | b64url)"
