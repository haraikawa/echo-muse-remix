#!/bin/sh
set -eu
umask 077
: "${MUSIC_IP:?Set MUSIC_IP}" "${MUSIC_LAN:?Set MUSIC_LAN}"
case "$MUSIC_IP" in ''|0.0.0.0|*[!0-9.]*) exit 1;; esac
mkdir -p cache
if [ ! -e server.key ]; then
  openssl req -newkey rsa:3072 -x509 -nodes -days 825 -keyout server.key -out server.crt -subj '/CN=echo-music.local' -addext "subjectAltName=IP:$MUSIC_IP" 2>/dev/null
fi
test -e access || openssl rand -hex 32 >access
printf 'LOCAL_UID=%s\nLOCAL_GID=%s\n' "$(id -u)" "$(id -g)" >.env
printf 'MUSIC_IP=%s\nMUSIC_LAN=%s\n' "$MUSIC_IP" "$MUSIC_LAN" >>.env
docker compose up -d --build
