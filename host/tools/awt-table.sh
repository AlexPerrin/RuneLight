#!/usr/bin/env bash
# Runs AwtTable on the JDK's java.awt and on the app's own (host/awt, or the sources given) and refuses an answer that differs.
#   host/tools/awt-table.sh [<sources>]     exit 0: the same. 1: three of each kind of answer that differs, the count last. Another: it could not run.
set -euo pipefail
here=$(dirname "$(readlink -f "$0")")
src=${1:-$here/../awt}
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -nowarn -d "$tmp/table" "$here/AwtTable.java"
javac -nowarn -Xlint:none --patch-module java.desktop="$src" -d "$tmp/awt" "$src"/java/awt/{Shape,Rectangle,Polygon,Point}.java "$src"/java/awt/geom/*.java
java -Djava.awt.headless=true -cp "$tmp/table" AwtTable > "$tmp/jdk"
java -Djava.awt.headless=true --patch-module java.desktop="$tmp/awt" -cp "$tmp/table" AwtTable > "$tmp/ours" 2> "$tmp/err" || cat "$tmp/err" >> "$tmp/ours"
awk -v ours="$tmp/ours" '
    { l = ""; getline l < ours; if (l == $0) next
      if (!n++) first = $0
      kind = $0; sub(/ = .*/, "", kind); gsub(/[(][^()]*([(][^()]*[)])?[^()]*[)]/, "", kind)
      if (++seen[kind] <= 3) { sub(/.* = /, "", l); print "  " $0 ", ours: " l } }
    END { if (!n) exit; for (k in seen) print "  " k ": " seen[k] " rows"
          print "java.awt answers " n " of " NR " rows unlike desktop, the first: " first; exit 1 }' "$tmp/jdk"
echo "java.awt answers as desktop"
