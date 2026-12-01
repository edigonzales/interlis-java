#!/bin/sh
set -eu

# Covers exactly the 23 cells recorded by the launcher, once per lane outside timings.
[ "$#" -ge 4 ] || {
    printf '%s\n' "Usage: $0 BASELINE_TREE CANDIDATE_TREE NEW_OUTPUT_DIR TIMING_TSV..." >&2
    exit 2
}
baseline=$(cd "$1" && pwd)
candidate=$(cd "$2" && pwd)
output=$3
shift 3
launcher=interlis-validator-cli/build/install/interlis-validator
java_home=${JAVA_HOME:?Set JAVA_HOME to Java 25}
export LC_ALL=C TZ=UTC
unset JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS INTERLIS_VALIDATOR_OPTS

mkdir "$output"
output=$(cd "$output" && pwd)
awk -F '\t' '
    FNR == 1 {
        if ($1 != "workload" || $3 != "pair" || $4 != "lane" || $11 != "expected_objects" || $12 != "expected_violations") exit 2
        next
    }
    $3 == 1 && $4 == "B" {
        cell = $1 "-" $2
        if (cell !~ /^[a-z0-9-]+$/ || seen[cell]++) exit 2
        if ($8 != 0 || $9 != "true" || $10 != 0 || $11 !~ /^[0-9]+$/ || $12 != 0) exit 2
        path = FILENAME
        sub(/[^\/]*$/, "", path)
        printf "%s\t%s\t%s\t%s%s/1-B/command.txt\n", cell, $11, $12, path, cell
        cells++
    }
    END { if (cells != 23) exit 2 }
' "$@" > "$output/cases.tsv"

compile() {
    probe="$2/tools/verification/ValidatorStoreProbe.java"
    mkdir "$output/$1-classes"
    "$java_home/bin/javac" -cp "$2/$launcher/lib/*" -d "$output/$1-classes" "$probe"
    git -C "$2" rev-parse HEAD > "$output/$1-commit.txt"
    shasum -a 256 "$probe" > "$output/$1-probe.sha256"
}

replay() {
    lane=$1 tree=$2 cell_dir=$3 objects=$4 violations=$5 recorded=$6
    set --
    {
        IFS= read -r recorded_launcher
        [ "${recorded_launcher##*/}" = interlis-validator ]
        while IFS= read -r argument; do set -- "$@" "$argument"; done
    } < "$recorded"
    set -- -Xms256m -Xmx2g -XX:+UseG1GC -cp "$output/$lane-classes:$tree/$launcher/lib/*" \
        guru.interlis.validator.cli.ValidatorStoreProbe coverage "$objects" "$violations" "$cell_dir/$lane-temp" "$@"
    printf '%s\n' "$java_home/bin/java" "$@" > "$cell_dir/$lane-command.txt"
    perl -e 'alarm 300; exec @ARGV or die $!' "$java_home/bin/java" "$@" \
        > "$cell_dir/$lane-report.tsv" 2> "$cell_dir/$lane-stderr.log"
}

compile B "$baseline"
if [ "$baseline" != "$candidate" ]; then compile C "$candidate"; fi
failed=0
while IFS="$(printf '\t')" read -r cell objects violations recorded; do
    printf '%s\n' "$cell" >&2
    cell_dir="$output/$cell"
    mkdir "$cell_dir"
    replay B "$baseline" "$cell_dir" "$objects" "$violations" "$recorded"
    if [ "$baseline" != "$candidate" ]; then
        replay C "$candidate" "$cell_dir" "$objects" "$violations" "$recorded"
        if ! diff -u "$cell_dir/B-report.tsv" "$cell_dir/C-report.tsv" > "$cell_dir/difference.diff"; then
            printf 'Different SDK report or unchecked coverage in %s\n' "$cell" >&2
            failed=1
        fi
    fi
done < "$output/cases.tsv"
exit "$failed"
