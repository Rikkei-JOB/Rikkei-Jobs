#!/bin/sh
set -eu
umask 077
[ "$#" -eq 2 ] || exit 2
case "$1" in dump|check) ;; *) exit 2 ;; esac
case "$2" in /backup/.partial-??????/database.dump) ;; *) exit 2 ;; esac
[ "$(realpath "$(dirname "$2")")" = "$(dirname "$2")" ] || exit 2
exec sh /tool/scripts/snapshot.sh "$1" "$2"
