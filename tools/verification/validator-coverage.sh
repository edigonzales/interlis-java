#!/bin/sh
set -eu

# Replays the launcher cells once per lane, outside timings.
case_count=23
if [ "${1:-}" = --p4 ]; then case_count=31; shift; fi
[ "$#" -ge 4 ] || {
    printf '%s\n' "Usage: $0 [--p4] BASELINE_TREE CANDIDATE_TREE NEW_OUTPUT_DIR TIMING_TSV..." >&2
    exit 2
}
baseline=$(cd "$1" && pwd)
candidate=$(cd "$2" && pwd)
output=$3
shift 3
launcher=interlis-validator-cli/build/install/interlis-validator
java_home=${JAVA_HOME:?Set JAVA_HOME to Java 25}
probe_source=$(cd "$(dirname "$0")" && pwd)/ValidatorStoreProbe.java
export LC_ALL=C TZ=UTC
unset JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS INTERLIS_VALIDATOR_OPTS

mkdir "$output"
output=$(cd "$output" && pwd)
awk -F '\t' -v required="$case_count" '
    function p4cell(workload, backend) {
        if (workload ~ /^(scalar-23|scalar-24|geometry|unique-four-23|p2-reference-24)$/)
            return backend ~ /^(memory|mvstore|file-pool)$/
        if (workload ~ /^(so-buildings|so-geology|fff-ag-complete)$/)
            return backend ~ /^(mvstore|file-pool)$/
        if (workload ~ /^(unique-text-23|unique-composite-24|area-23|area-24|without-gaps-24)$/)
            return backend ~ /^(memory|mvstore)$/
        return 0
    }
    FNR == 1 {
        if ($1 != "workload" || $3 != "pair" || $4 != "lane" || $11 != "expected_objects" || $12 != "expected_violations") exit 2
        next
    }
    $3 == 1 && $4 == "B" {
        cell = $1 "-" $2
        if (cell !~ /^[a-z0-9-]+$/ || seen[cell]++) exit 2
        if (required == 31 && !p4cell($1, $2)) exit 2
        expected_exit = required == 31 && $1 == "fff-ag-complete" ? 5 : 0
        if ($8 != expected_exit || $9 != "true" || $10 != expected_exit || $11 !~ /^[0-9]+$/ || $12 != 0) exit 2
        path = FILENAME
        sub(/[^\/]*$/, "", path)
        printf "%s\t%s\t%s\t%s\t%s%s/1-B/command.txt\n", cell, $11, $12, expected_exit, path, cell
        cells++
    }
    END { if (cells != required) exit 2 }
' "$@" > "$output/cases.tsv"

compile() {
    probe="$2/tools/verification/ValidatorStoreProbe.java"
    if [ "$case_count" = 31 ]; then probe=$probe_source; fi
    mkdir "$output/$1-classes"
    "$java_home/bin/javac" -cp "$2/$launcher/lib/*" -d "$output/$1-classes" "$probe"
    git -C "$2" rev-parse HEAD > "$output/$1-commit.txt"
    shasum -a 256 "$probe" > "$output/$1-probe.sha256"
}

replay() {
    lane=$1 tree=$2 cell_dir=$3 objects=$4 violations=$5 expected_exit=$6 recorded=$7
    set --
    {
        IFS= read -r recorded_launcher
        [ "${recorded_launcher##*/}" = interlis-validator ]
        while IFS= read -r argument; do set -- "$@" "$argument"; done
    } < "$recorded"
    if [ "$expected_exit" = 5 ]; then
        set -- --expected-unchecked 'NO_VIOLATION_IN_AVAILABLE_SCOPE predefined:ILI23:METAOBJECT.NameUnique' "$@"
    fi
    set -- -Xms256m -Xmx2g -XX:+UseG1GC -cp "$output/$lane-classes:$tree/$launcher/lib/*" \
        guru.interlis.validator.cli.ValidatorStoreProbe coverage "$objects" "$violations" "$cell_dir/$lane-temp" "$@"
    printf '%s\n' "$java_home/bin/java" "$@" > "$cell_dir/$lane-command.txt"
    perl -e 'alarm 300; exec @ARGV or die $!' "$java_home/bin/java" "$@" \
        > "$cell_dir/$lane-report.tsv" 2> "$cell_dir/$lane-stderr.log"
}

compile B "$baseline"
if [ "$baseline" != "$candidate" ]; then compile C "$candidate"; fi
failed=0
while IFS="$(printf '\t')" read -r cell objects violations expected_exit recorded; do
    printf '%s\n' "$cell" >&2
    cell_dir="$output/$cell"
    mkdir "$cell_dir"
    replay B "$baseline" "$cell_dir" "$objects" "$violations" "$expected_exit" "$recorded"
    if [ "$baseline" != "$candidate" ]; then
        replay C "$candidate" "$cell_dir" "$objects" "$violations" "$expected_exit" "$recorded"
        if ! diff -u "$cell_dir/B-report.tsv" "$cell_dir/C-report.tsv" > "$cell_dir/difference.diff"; then
            printf 'Different SDK report or unchecked coverage in %s\n' "$cell" >&2
            failed=1
        fi
    fi
done < "$output/cases.tsv"
exit "$failed"
