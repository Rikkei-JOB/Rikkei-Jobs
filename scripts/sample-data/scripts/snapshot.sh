#!/bin/sh
# The host provides a private staging file and runs this in PostgreSQL 16.
# Only the dump needs a connection. Validation never restores into a server.
set -eu
umask 077
[ "$#" -eq 2 ] || exit 2
file=$2
case "$file" in /*) ;; *) exit 2 ;; esac
[ ! -L "$file" ] || exit 2

case "$1" in
  dump)
    [ -n "${PGDATABASE:-}" ] && [ -n "${PGUSER:-}" ] && [ ! -e "$file" ] || exit 2
    set -C
    pg_dump -w -Fc --no-owner --no-privileges > "$file" 2>/dev/null
    ;;
  check)
    [ -f "$file" ] || exit 2
    toc=$(pg_restore --list "$file" 2>/dev/null)
    for table in datasets entries edges operations runs; do
      printf '%s\n' "$toc" | grep -Fq " TABLE DATA sample_data $table " || exit 1
    done
    # Listing reads only the table of contents. Walk the data blocks as well.
    pg_restore --file=/dev/null "$file" 2>/dev/null
    ;;
  *) exit 2 ;;
esac
