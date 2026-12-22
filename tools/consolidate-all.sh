#!/bin/sh
# Consolidates every law from a norsk-lovtidend cache and writes the result to konsolidert/.
# Run by hand when the consolidation code has changed. Output is deterministic and committed.
#
# Usage: tools/consolidate-all.sh [path-to-norsk-lovtidend]
#
# The norsk-lovtidend copy is expected at ../norsk-lovtidend (sibling of this repo),
# or at the path given as first argument. It is not committed; clone it from
# https://github.com/HNygard/norsk-lovtidend (about 250 MB).

set -e

cd "$(dirname "$0")/.."

LOVTIDEND="${1:-../norsk-lovtidend}"
CACHE="$LOVTIDEND/cache"
OUT="konsolidert"

if [ ! -d "$CACHE" ]; then
    echo "No norsk-lovtidend cache at $CACHE" >&2
    echo "Clone it: git clone https://github.com/HNygard/norsk-lovtidend $LOVTIDEND" >&2
    exit 1
fi

echo "Updating norsk-lovtidend..."
git -C "$LOVTIDEND" pull --ff-only -q 2>/dev/null || echo "  (could not pull; using existing copy)"

echo "Building..."
mvn compile dependency:build-classpath -Dmdep.outputFile=target/classpath -q

echo "Consolidating all laws from $CACHE to $OUT/ ..."
java -Xmx2g -cp "target/classes:$(cat target/classpath)" no.law.amendment.ConsolidateAll "$CACHE" "$OUT"

echo "Done. $(ls "$OUT" | wc -l) files in $OUT/"
