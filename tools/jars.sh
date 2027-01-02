# Sourced: the jars tools/deps.txt pins, so that a version is written there alone.
#   jar_of <artifact>   the path of its jar, <artifact>-<version>.jar or <artifact>_<version>.jar; fails where its row or the jar is missing
#   HOST_JARS           RuneLite's API and client and all they run on, of which the plugin host is made: the rows that name no directory
_repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
jar_of() {
    local f
    f=$(awk -v a="$1" '{ n = split($2, p, "/"); name = p[n]; sub(/[-_][0-9].*/, "", name) } name == a { print ($3 ? $3 : "runelite") "/" p[n]; exit }' "$_repo/tools/deps.txt")
    [[ -n $f && -f $_repo/re/$f ]] || { echo "no jar of $1${f:+ (re/$f)} -> a row of tools/deps.txt, then tools/setup.sh jars" >&2; return 1; }
    echo "$_repo/re/$f"
}
mapfile -t HOST_JARS < <(awk -v d="$_repo/re/runelite/" 'NF == 2 { n = split($2, p, "/"); print d p[n] }' "$_repo/tools/deps.txt")
