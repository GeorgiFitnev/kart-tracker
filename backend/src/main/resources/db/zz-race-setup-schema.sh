#!/bin/sh
set -eu

: "${MYSQL_ROOT_PASSWORD:?MYSQL_ROOT_PASSWORD is required}"
: "${RACE_SETUP_DB_PASSWORD:?RACE_SETUP_DB_PASSWORD is required}"

case "$RACE_SETUP_DB_PASSWORD" in
    *[!0123456789abcdefABCDEF]*|'')
        echo "RACE_SETUP_DB_PASSWORD must be hexadecimal" >&2
        exit 1
        ;;
esac
if [ "${#RACE_SETUP_DB_PASSWORD}" -lt 32 ]; then
    echo "RACE_SETUP_DB_PASSWORD must contain at least 32 hexadecimal characters" >&2
    exit 1
fi

DB_HOST=${DB_HOST:-localhost}
SCHEMA_FILE=${RACE_SETUP_SCHEMA_SQL:-"$(dirname -- "$0")/zz-race-setup-schema.sql"}

mysql -h "$DB_HOST" -uroot -p"$MYSQL_ROOT_PASSWORD" <<SQL
CREATE DATABASE IF NOT EXISTS karttracker_race_setup
    CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'race_setup'@'%' IDENTIFIED BY '${RACE_SETUP_DB_PASSWORD}';
ALTER USER 'race_setup'@'%' IDENTIFIED BY '${RACE_SETUP_DB_PASSWORD}';
GRANT ALL PRIVILEGES ON karttracker_race_setup.* TO 'race_setup'@'%';
SQL

mysql -h "$DB_HOST" -uroot -p"$MYSQL_ROOT_PASSWORD" < "$SCHEMA_FILE"
