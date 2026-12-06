#!/bin/sh
set -eu

cd "$(dirname "$0")/.."
root=${VALIDATOR_BENCHMARK_ROOT:-"$PWD/build/validator-benchmark"}
inputs="$root/continue-inputs"
p2_inputs="$root/p2-reference-inputs"
p2_extra_inputs="$root/p2-extra-inputs"
p4_inputs="$root/p4/inputs"
export LC_ALL=C TZ=UTC
export JAVA_OPTS="-Xms256m -Xmx2g -XX:+UseG1GC"
unset JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS INTERLIS_VALIDATOR_OPTS
# Keep timeouts outside the validator and use the same limit for every lane.
timeout_seconds=300

write_manifest() (
    cd "$1"
    find . -type f | sort | while IFS= read -r file; do
        shasum -a 256 "$file"
    done
)

prepare() {
    source_dir=${1:-"$root/inputs"}
    [ ! -e "$inputs" ] || { printf 'Inputs already frozen in %s\n' "$inputs" >&2; exit 2; }
    mkdir -p "$root"
    temporary=$(mktemp -d "$root/continue-inputs.XXXXXX")
    trap 'rm -rf "$temporary"' EXIT
    for workload in so-buildings so-geology; do
        mkdir "$temporary/$workload"
        cp -pR "$source_dir/$workload/data.xtf" "$source_dir/$workload/models" "$temporary/$workload/"
    done
    mkdir -p "$temporary/geometry/models"
    cp -pR "$source_dir/fff-ag/models/." "$temporary/geometry/models/"
    # Keep the first 1000 areas, all their reference targets and the metadata basket.
    fff="$source_dir/fff-ag/data.xtf"
    awk '
        /^<Fruchtfolgeflaechen_LV95_V1.Geobasisdaten.Fruchtfolgeflaeche TID=/ && ++areas <= 1000 {
            if (!match($0, /<Qualitaet_FFF REF="[^"]+"/)) exit 1
            print substr($0, RSTART + 20, RLENGTH - 21)
        }
        END { if (areas < 1000) exit 1 }
    ' "$fff" > "$temporary/quality-ids"
    awk '
        NR == FNR { targets[$0] = 1; next }
        /^<Fruchtfolgeflaechen_LV95_V1.Geobasisdaten.Qualitaet_kantonal TID=/ {
            match($0, / TID="[^"]+"/)
            if (!targets[substr($0, RSTART + 6, RLENGTH - 7)]) next
        }
        /^<Fruchtfolgeflaechen_LV95_V1.Geobasisdaten.Fruchtfolgeflaeche TID=/ && ++areas > 1000 { next }
        { print }
    ' "$temporary/quality-ids" "$fff" > "$temporary/geometry/fff-ag.xtf"
    rm "$temporary/quality-ids"
    fixture=interlis-validator-cli/src/test/resources/geometry/area-radius-23
    cp "$fixture/AreaBoundaryRadius.ili" "$temporary/geometry/models/"
    cp "$fixture/opposite-signed-radii.xtf" "$temporary/geometry/area.xtf"
    cat > "$temporary/geometry/models/INTERLIS_ext.ili" <<'MODEL'
INTERLIS 2.3;
CONTRACTED TYPE MODEL INTERLIS_ext (en) AT "http://www.interlis.ch/models" VERSION "2016-05-30" =
  FUNCTION areAreas3(Objects: OBJECTS OF ANYCLASS; SurfaceBag: TEXT; SurfaceAttr: TEXT): BOOLEAN;
END INTERLIS_ext.
MODEL
    sed -e 's/AreaBoundaryRadius/SurfaceArcBoundary/g' -e 's/^MODEL /CONTRACTED MODEL /' \
        -e 's/^  DOMAIN/  IMPORTS INTERLIS_ext;\
  DOMAIN/' \
        -e 's/shape : AREA/shape : SURFACE/' \
        -e 's/^    END Object;/      SET CONSTRAINT INTERLIS_ext.areAreas3(ALL, UNDEFINED, "shape");\
    END Object;/' \
        "$fixture/AreaBoundaryRadius.ili" > "$temporary/geometry/models/SurfaceArcBoundary.ili"
    sed 's/AreaBoundaryRadius/SurfaceArcBoundary/g' "$fixture/opposite-signed-radii.xtf" \
        > "$temporary/geometry/surface.xtf"
    awk '
        !c && /<C1>0<\/C1>/ { sub(">0<", ">false<"); c = 1 }
        !a && /<A2>10<\/A2>/ { sub(">10<", ">abc<"); a = 1 }
        { print }
        END { if (!(c && a)) exit 1 }
    ' "$temporary/geometry/area.xtf" > "$temporary/geometry/area-damaged.xtf"

    for version in 23 24; do
        model=Scalar$version
        directory="$temporary/scalar-$version"
        mkdir -p "$directory/models"
        cat > "$directory/models/$model.ili" <<MODEL
INTERLIS 2.${version#2};
MODEL $model (en) AT "https://example.org/validator-benchmark" VERSION "1" =
  TOPIC Data =
    STRUCTURE Detail =
      delta : MANDATORY -1000.00 .. 1000.00;
      label : MANDATORY TEXT*40;
    END Detail;
    CLASS Target =
      label : MANDATORY TEXT*40;
    END Target;
    CLASS Item =
      sample : MANDATORY 1.00 .. 1000000.00;
      enabled : MANDATORY BOOLEAN;
      choice : MANDATORY (light, dark(red, blue));
      label : MANDATORY TEXT*40;
      details : LIST {2} OF Detail;
      UNIQUE sample;
    END Item;
    ASSOCIATION Link =
      target -- {1} Target;
      items -- {0..*} Item;
    END Link;
  END Data;
END $model.
MODEL
        cases=valid
        if [ "$version" = 23 ]; then cases="valid mixed frequent"; fi
        for values in $cases; do
            awk -v model="$model" -v version="$version" -v values="$values" '
                BEGIN {
                    print "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    tag = version == 23 ? model ".Data." : ""
                    basket = version == 23 ? model ".Data" : "Data"
                    namespace = "http://www.interlis.ch/"
                    if (version == 23) {
                        print "<TRANSFER xmlns=\"" namespace "INTERLIS2.3\">"
                        print "<HEADERSECTION VERSION=\"2.3\" SENDER=\"benchmark\"><MODELS><MODEL NAME=\"" model "\" VERSION=\"1\" URI=\"https://example.org/validator-benchmark\"/></MODELS></HEADERSECTION>"
                        print "<DATASECTION>"
                    } else {
                        print "<i:transfer xmlns:i=\"" namespace "xtf/2.4/INTERLIS\" xmlns=\"" namespace "xtf/2.4/" model "\">"
                        print "<i:headersection><i:models><i:model>" model "</i:model></i:models><i:sender>benchmark</i:sender></i:headersection>"
                        print "<i:datasection>"
                    }
                    bid = version == 23 ? "BID" : "i:bid"
                    tid = version == 23 ? "TID" : "i:tid"
                    ref = version == 23 ? "REF" : "i:ref"
                    for (b = 1; b <= 3; b++) {
                        print "<" basket " " bid "=\"basket-" b "\">"
                        for (t = 1; t <= 12; t++)
                            print "<" tag "Target " tid "=\"target-" b "-" t "\"><label>Target " t "</label></" tag "Target>"
                        for (i = 1; i <= 20000; i++) {
                            n = (b - 1) * 20000 + i
                            number = n ".00"
                            enabled = i % 2 ? "true" : "false"
                            choice = i % 3 ? "dark.red" : "light"
                            if (values == "mixed" && n == 1 || values == "frequent" && n % 2 == 0) number = "abc"
                            if (values == "mixed" && n == 20001) enabled = "maybe"
                            if (values == "mixed" && n == 59999) choice = "dark..red"
                            printf "<%sItem %s=\"item-%d\"><sample>%s</sample><enabled>%s</enabled><choice>%s</choice><label>Measurement &amp; notes %d</label><details>", tag, tid, n, number, enabled, choice, n
                            for (d = 1; d <= 2; d++) {
                                if (d == 2 && version == 24) printf "</details><details>"
                                printf "<%sDetail><delta>%d.25</delta><label>Detail %d</label></%sDetail>", tag, i % 1000, d, tag
                            }
                            printf "</details><target %s=\"target-%d-%d\"/></%sItem>\n", ref, b, i % 12 + 1, tag
                        }
                        print "</" basket ">"
                    }
                    print (version == 23 ? "</DATASECTION></TRANSFER>" : "</i:datasection></i:transfer>")
                }
            ' > "$directory/$values.xtf"
        done
    done
    sh tools/verification/prepare-validator-dataset.sh "$temporary"
    write_manifest "$temporary" > "$inputs.sha256"
    mv "$temporary" "$inputs"
    trap - EXIT
}

prepare_p2() {
    destination=$1
    shift
    [ ! -e "$destination" ] || { printf 'Inputs already frozen in %s\n' "$destination" >&2; exit 2; }
    mkdir -p "$root"
    temporary=$(mktemp -d "$destination.XXXXXX")
    trap 'rm -rf "$temporary"' EXIT
    sh tools/verification/prepare-validator-dataset.sh "$temporary" "$@"
    write_manifest "$temporary" > "$destination.sha256"
    mv "$temporary" "$destination"
    trap - EXIT
}

measure() {
    lane=$1
    executable=$2
    revision=$3
    sample="$output/$workload-$backend/$pair-$lane"
    mkdir -p "$sample/temp" || exit 1
    directory="$inputs/$workload"
    case $workload in
        p2-reference-24) directory="$p2_inputs/$workload" ;;
        area-23|area-24|without-gaps-24|fff-ag-complete) directory="$p4_inputs/$workload" ;;
    esac
    set -- --offline --repository "$directory/models" --storage "$backend" --json --max-diagnostics 16
    if [ "$backend" != memory ]; then set -- "$@" --temp-dir "$sample/temp"; fi
    case $workload in
        scalar-*)
            if [ "${values:-}" = p2-frequent-24 ]; then
                set -- "$@" "$p2_extra_inputs/scalar-24/frequent.xtf"
            else
                set -- "$@" "$directory/${values:-valid}.xtf"
            fi ;;
        geometry)
            set -- "$@" --model Fruchtfolgeflaechen_LV95_V1 --model Fruchtfolgeflaechen_LV03_V1 \
                --model AreaBoundaryRadius --model SurfaceArcBoundary \
                "$directory/fff-ag.xtf" "$directory/${area:-area}.xtf" "$directory/surface.xtf" ;;
        p2-reference-24)
            east=sector-east
            if [ "${values:-}" = p2-reference-damaged ]; then east=sector-east-damaged; fi
            set -- "$@" "$directory/$east.xtf" "$directory/sector-west.xtf" ;;
        fff-ag-complete) set -- "$@" "$directory/data.xtf" ;;
        *) set -- "$@" "$directory/${values:-data}.xtf" ;;
    esac
    if [ "$mode" = profile ] || [ "$mode" = damaged-profile ]; then
        INTERLIS_VALIDATOR_OPTS="-XX:StartFlightRecording=settings=profile,filename=$sample/run.jfr,dumponexit=true -Xlog:gc*,safepoint:file=$sample/gc.log:uptimemillis,level,tags"
        export INTERLIS_VALIDATOR_OPTS
        # Keep JFR startup output out of the JSON report.
        INTERLIS_VALIDATOR_OPTS="$INTERLIS_VALIDATOR_OPTS -Xlog:jfr+startup=off"
    fi
    printf '%s\n' "$executable" "$@" > "$sample/command.txt"
    exit_code=0
    if [ -n "${VALIDATOR_BENCHMARK_PROCESS:-}" ]; then
        "$VALIDATOR_BENCHMARK_PROCESS" "$sample" "$timeout_seconds" "$executable" "$@" \
            > "$sample/report.json" 2> "$sample/stderr.log" || exit_code=$?
    else
        # The launcher execs Java. Keep the alarm and RSS measurement on that process.
        set -- perl -e 'alarm shift; exec @ARGV or die $!' "$timeout_seconds" "$executable" "$@"
        if [ "$os" = Darwin ]; then
            /usr/bin/time -lp -o "$sample/time.txt" "$@" \
                > "$sample/report.json" 2> "$sample/stderr.log" || exit_code=$?
        else
            /usr/bin/time -f 'real %e\nrss_kib %M' -o "$sample/time.txt" "$@" \
                > "$sample/report.json" 2> "$sample/stderr.log" || exit_code=$?
        fi
    fi
    if [ "$os" = Darwin ] && [ -z "${VALIDATOR_BENCHMARK_PROCESS:-}" ]; then
        rss=$(awk '/maximum resident set size$/ { print $1 }' "$sample/time.txt")
    else
        rss=$(awk '/^rss_kib / { printf "%.0f\n", $2 * 1024 }' "$sample/time.txt")
    fi
    elapsed=$(awk '/^real / { print $2 }' "$sample/time.txt")
    cleaned=true
    if ! rmdir "$sample/temp"; then cleaned=false; fi
    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' \
        "$workload" "$backend" "$pair" "$lane" "$revision" "$elapsed" "$rss" "$exit_code" "$cleaned" \
        "$expected_exit" "$expected_objects" "$expected_violations" "${values:-${area:-}}" >> "$output/timing.tsv"
    case $mode in
        profile|damaged-profile) [ -s "$sample/run.jfr" ] && [ -s "$sample/gc.log" ] ;;
    esac
}

measure_damaged() {
    measure B "$baseline" "$baseline_sha"
    if [ "$baseline_tree" != "$candidate_tree" ]; then
        measure C "$candidate" "$candidate_sha"
    fi
}

verify_manifest() (
    manifest="$1.sha256"
    cd "$1"
    [ -z "$(find . -type l -print)" ] || exit 1
    files=$(find . -type f -print | sort)
    expected=$(sed 's/^[^ ]*  //' "$manifest")
    if [ "$files" != "$expected" ]; then
        printf 'Input file set differs from the frozen manifest\n' >&2
        exit 1
    fi
    shasum -c "$manifest"
)

verify_inputs() {
    verify_manifest "$inputs" > "$output/inputs-check.txt"
}

cell() {
    if [ "${list_cells:-}" = yes ]; then
        printf '%s/%s ' "$1" "$2"
        return
    fi
    if [ "$mode" = targeted ]; then
        case " $target_cells " in *" $1/$2 "*) ;; *) return ;; esac
    fi
    workload=$1 backend=$2 expected_objects=$3 expected_exit=${4:-0} expected_violations=0 values=${5:-} area=
    measure_cell
}

measure_cell() {
    printf '%s / %s\n' "$workload" "$backend" >&2
    for pair in $(seq "$pairs"); do
        if [ "$mode" = baseline ] || [ "$mode" = p6-baseline ] \
            || { [ "$mode" = profile ] && [ "$baseline_tree" = "$candidate_tree" ]; }; then
            measure B "$baseline" "$baseline_sha"
        elif [ "$((pair % 2))" = 1 ]; then
            measure B "$baseline" "$baseline_sha"
            measure C "$candidate" "$candidate_sha"
        else
            measure C "$candidate" "$candidate_sha"
            measure B "$baseline" "$baseline_sha"
        fi
    done
}

run() {
    mode=$1
    baseline_tree=$(cd "$2" && pwd)
    candidate_tree=$(cd "$3" && pwd)
    output="$root/$4"
    baseline_sha=$(git -C "$baseline_tree" rev-parse HEAD)
    candidate_sha=$(git -C "$candidate_tree" rev-parse HEAD)
    launcher=interlis-validator-cli/build/install/interlis-validator/bin/interlis-validator
    baseline="$baseline_tree/$launcher"
    candidate="$candidate_tree/$launcher"
    [ -x "$baseline" ]
    [ -x "$candidate" ]
    [ -x /usr/bin/time ]
    [ -x "${JAVA_HOME:?Set JAVA_HOME to Java 25}/bin/java" ]
    list_cells=no
    selection=all
    case $mode in
        probe|profile|baseline) selection=${5:-all} ;;
        geology-rss) selection=geology-rss ;;
        p2-main|p3-main|p4-main|p6-baseline|p6-main|targeted) selection=p2-all ;;
        p6-screen|p6-errors) selection=$mode ;;
        p2-damaged) selection=p2-reference ;;
        p2-frequent-24) selection=p2-frequent-24 ;;
    esac
    case $mode in
        p6-baseline) [ "$baseline_tree" = "$candidate_tree" ] ;;
        p6-screen|p6-main|p6-errors|targeted) [ "$baseline_tree" != "$candidate_tree" ] ;;
    esac
    if [ "$mode" = targeted ]; then
        case ${5:-} in
            4) scored_pairs=4 pairs=5 ;;
            20) scored_pairs=20 pairs=22 ;;
            *) printf '%s\n' 'targeted requires 4 or 20 scored pairs followed by workload/backend IDs' >&2; exit 2 ;;
        esac
        target_cells=$(select_cells "$@")
    fi
    git -C "$baseline_tree" diff --quiet HEAD
    case $mode in
        p2-main|p3-main|p4-main|p6-baseline|p6-main|p6-errors|targeted)
        for tree in "$baseline_tree" "$candidate_tree"; do
            if [ -n "$(git -C "$tree" status --porcelain)" ]; then
                printf 'Paired measurements require a clean worktree: %s\n' "$tree" >&2
                exit 1
            fi
        done ;;
    esac
    mkdir "$output"
    os=$(uname -s)
    {
        date -u +'%Y-%m-%dT%H:%M:%SZ'
        uname -a
        if [ "$os" = Darwin ]; then
            sw_vers
            sysctl hw.model machdep.cpu.brand_string hw.logicalcpu hw.memsize
            pmset -g batt
            vm_stat
        fi
        printf 'Baseline: %s (%s)\nCandidate: %s (%s)\nJAVA_OPTS=%s\nTimeout: %ss\nTemp roots: %s\n' \
            "$baseline_sha" "$baseline_tree" "$candidate_sha" "$candidate_tree" "$JAVA_OPTS" "$timeout_seconds" "$output"
        if [ -n "${VALIDATOR_BENCHMARK_PROCESS:-}" ]; then
            shasum -a 256 "$VALIDATOR_BENCHMARK_PROCESS"
        fi
        shasum -a 256 tools/benchmark-validator.sh tools/verification/ValidatorBenchmarkProbe.java
        "${JAVA_HOME:?Set JAVA_HOME to Java 25}/bin/java" -XshowSettings:properties -version 2>&1 \
            | awk '/java.home =|java.runtime.version =|java.vendor =|vm version/'
    } > "$output/environment.txt"
    if [ "$mode" = targeted ]; then
        for target in $target_cells; do
            printf '%s\n' "$target"
            case $target in
                p2-reference-24/*) check_inputs=$p2_inputs check_log=p2-inputs-check.txt ;;
                area-23/*|area-24/*|without-gaps-24/*|fff-ag-complete/*)
                    check_inputs=$p4_inputs check_log=p4-inputs-check.txt ;;
                *) check_inputs=$inputs check_log=inputs-check.txt ;;
            esac
            [ -f "$output/$check_log" ] || verify_manifest "$check_inputs" > "$output/$check_log"
        done > "$output/cells.txt"
        printf 'Scored pairs: %s\nWarmup pairs: %s\n' "$scored_pairs" "$((pairs - scored_pairs))" >> "$output/environment.txt"
    else
        if [ "$selection" != p2-reference ] && [ "$selection" != area ]; then verify_inputs; fi
        case $selection in
            p2-all|p2-reference) verify_manifest "$p2_inputs" > "$output/p2-inputs-check.txt" ;;
            p2-frequent-24|p6-errors) verify_manifest "$p2_extra_inputs" > "$output/p2-extra-inputs-check.txt" ;;
        esac
        case $mode:$selection in
            p4-main:*|p6-*:*|*:area) verify_manifest "$p4_inputs" > "$output/p4-inputs-check.txt" ;;
        esac
    fi
    if [ "$mode" = probe ] || [ "$mode" = p6-screen ]; then
        git -C "$candidate_tree" status --porcelain > "$output/candidate-status.txt"
        git -C "$candidate_tree" diff --binary HEAD > "$output/candidate.diff"
    else
        git -C "$candidate_tree" diff --quiet HEAD
    fi
    for lane in B C; do
        install=$baseline
        if [ "$lane" = C ]; then install=$candidate; fi
        (cd "${install%/bin/interlis-validator}" && shasum -a 256 bin/interlis-validator lib/*.jar) \
            > "$output/artifacts-$lane.sha256"
    done
    printf 'workload\tbackend\tpair\tlane\tcommit\tseconds\trss_bytes\texit\tcleaned\texpected_exit\texpected_objects\texpected_violations\tinput_variant\n' \
        > "$output/timing.tsv"
    case $mode in
        main|p2-main|p3-main|p4-main|p6-main|geology-rss) pairs=22 ;;
        baseline|p6-baseline) pairs=4 ;;
        p6-screen|p6-errors) pairs=10 ;;
        probe) pairs=2 ;;
        profile) pairs=1 ;;
        damaged|damaged-profile)
            backend=memory expected_exit=1
            workload=scalar-23 expected_objects=60036
            pair=1 values=mixed expected_violations=3
            measure_damaged
            pair=2 values=frequent expected_violations=30000
            measure_damaged
            workload=geometry expected_objects=2005
            pair=1 values= area=area-damaged expected_violations=2
            measure_damaged
            workload=unique-four-23 expected_objects=50000 area=
            pair=1 values=few-errors expected_violations=3
            measure_damaged
            pair=2 values=frequent-errors expected_violations=10900
            measure_damaged
            workload=unique-reference-24 expected_objects=2000
            pair=1 values=duplicate expected_violations=1
            measure_damaged
            verify_reports
            if [ "$mode" = damaged-profile ]; then summarize_recordings; fi
            return ;;
        p2-damaged)
            workload=p2-reference-24 expected_exit=1 expected_objects=13200 expected_violations=3
            pair=1 values=p2-reference-damaged
            for backend in memory mvstore file-pool; do measure_damaged; done
            verify_reports
            return ;;
        p2-frequent-24)
            workload=scalar-24 backend=memory expected_exit=1 expected_objects=60036 expected_violations=30000
            pair=1 values=p2-frequent-24
            measure_damaged
            verify_reports
            return ;;
    esac
    case $selection in
        scalar)
            cell scalar-23 memory 60036
            cell scalar-24 memory 60036 ;;
        geometry) cell geometry memory 2005 ;;
        area) area_cells ;;
        geology-rss) cell so-geology mvstore 15195 ;;
        dataset)
            cell unique-four-23 memory 50000
            cell unique-four-23 mvstore 50000
            cell unique-composite-24 mvstore 50000 ;;
        cores)
            cell scalar-23 memory 60036
            cell unique-four-23 memory 50000
            cell unique-composite-24 mvstore 50000
            cell so-geology mvstore 15195 ;;
        reference-scalar)
            cell unique-none-23 memory 50000
            cell unique-number-23 memory 50000 ;;
        p2-reference) reference_cells ;;
        p6-screen)
            cell so-buildings mvstore 112210
            cell so-geology mvstore 15195
            cell fff-ag-complete mvstore 19123 5 fff-ag-complete
            cell scalar-23 memory 60036
            cell area-24 mvstore 1327
            workload=geometry backend=memory expected_exit=1 expected_objects=2005 expected_violations=2
            values= area=area-damaged
            measure_cell ;;
        p6-errors)
            backend=memory expected_exit=1
            workload=geometry expected_objects=2005 expected_violations=2 values= area=area-damaged
            measure_cell
            workload=scalar-23 expected_objects=60036 expected_violations=30000 values=frequent area=
            measure_cell
            workload=scalar-24 values=p2-frequent-24
            measure_cell ;;
        all|historical|p2-all) dataset_cells ;;
        *) printf 'Unknown probe selection %s\n' "$selection" >&2; exit 2 ;;
    esac
    case $mode in p4-main|p6-baseline|p6-main|targeted) area_cells ;; esac
    failed=0
    verify_reports || failed=1
    if [ "$mode" = profile ]; then summarize_recordings; fi
    case $mode in
    main|p2-main|p3-main|p4-main|geology-rss)
        "$JAVA_HOME/bin/java" -cp "${candidate%/bin/interlis-validator}/lib/*" \
            tools/verification/ValidatorBenchmarkProbe.java pairs "$output/runs.tsv" "$mode" \
            > "$output/results.md" || failed=1 ;;
    targeted)
        "$JAVA_HOME/bin/java" -cp "${candidate%/bin/interlis-validator}/lib/*" \
            tools/verification/ValidatorBenchmarkProbe.java targeted-pairs "$output/runs.tsv" "$scored_pairs" "$output/cells.txt" \
            > "$output/results.md" || failed=1 ;;
    esac
    if [ "$mode" = p3-main ] || [ "$mode" = p4-main ]; then
        singlepass_output="$output/singlepass"
        singlepass "$baseline_tree" "$candidate_tree" "$4/singlepass" 22 paired
        "$JAVA_HOME/bin/java" -cp "${candidate%/bin/interlis-validator}/lib/*" \
            tools/verification/ValidatorBenchmarkProbe.java singlepass-pairs "$singlepass_output/runs.tsv" \
            > "$singlepass_output/results.md" || failed=1
        for version in 23 24; do
            for lane in B C; do
                executable=$baseline
                if [ "$lane" = C ]; then executable=$candidate; fi
                perl -e 'alarm shift; exec @ARGV or die $!' "$timeout_seconds" "$JAVA_HOME/bin/java" \
                    -Xms256m -Xmx2g -XX:+UseG1GC -cp "${executable%/bin/interlis-validator}/lib/*" \
                    tools/verification/ValidatorBenchmarkProbe.java "$version" "$inputs/scalar-$version/valid.xtf" \
                    "$singlepass_output/$version-$lane.report" > "$singlepass_output/$version-$lane.replay.tsv"
            done
            diff -u "$singlepass_output/$version-B.report" "$singlepass_output/$version-C.report" \
                > "$singlepass_output/$version-report.diff" || failed=1
        done
    fi
    case $mode in
        p6-baseline|p6-main) singlepass "$baseline_tree" "$candidate_tree" "$4/singlepass" "$pairs" reports ;;
    esac
    return "$failed"
}

select_cells() (
    shift 5
    if [ "$#" -eq 0 ]; then
        printf '%s\n' 'Select at least one workload/backend ID' >&2
        exit 2
    fi
    available=$(list_cells=yes; dataset_cells; area_cells)
    chosen=
    for target do
        case $target in
            ''|*[!a-z0-9/-]*) printf 'Invalid workload/backend: %s\n' "$target" >&2; exit 2 ;;
        esac
        case " $available " in
            *" $target "*) ;;
            *) printf 'Unknown workload/backend: %s\n' "$target" >&2; exit 2 ;;
        esac
        case " $chosen " in
            *" $target "*) printf 'Duplicate workload/backend: %s\n' "$target" >&2; exit 2 ;;
        esac
        chosen="$chosen $target"
    done
    printf '%s\n' "$chosen"
)

dataset_cells() {
    for backend in memory mvstore file-pool; do
        cell scalar-23 "$backend" 60036
        cell scalar-24 "$backend" 60036
        cell geometry "$backend" 2005
    done
    for backend in mvstore file-pool; do
        cell so-buildings "$backend" 112210
        cell so-geology "$backend" 15195
    done
    if [ "$selection" != historical ]; then
        for backend in memory mvstore file-pool; do
            cell unique-four-23 "$backend" 50000
        done
        for backend in memory mvstore; do
            cell unique-text-23 "$backend" 50000
            cell unique-composite-24 "$backend" 50000
        done
    fi
    if [ "$selection" = p2-all ]; then reference_cells; fi
}

reference_cells() {
    for backend in memory mvstore file-pool; do cell p2-reference-24 "$backend" 13200; done
}

area_cells() {
    for backend in memory mvstore; do
        cell area-23 "$backend" 1315
        cell area-24 "$backend" 1327
        cell without-gaps-24 "$backend" 1315
    done
    for backend in mvstore file-pool; do
        cell fff-ag-complete "$backend" 19123 5 fff-ag-complete
    done
}

verify_reports() {
    "$JAVA_HOME/bin/java" -cp "${candidate%/bin/interlis-validator}/lib/*" \
        tools/verification/ValidatorBenchmarkProbe.java reports "$output" > "$output/runs.tsv"
}

summarize_recordings() {
    printf 'sample\tobjects\tallocation_estimated_bytes\tallocation_estimated_bytes_per_object\tpeak_heap_observed_at_gc_bytes\tcollections\tgc_pause_ns\tgc_cpu_ns\tthrowables_sampled\tpeak_committed_at_gc_bytes\tpeak_heap_after_gc_bytes\n' \
        > "$output/profile.tsv"
    "$JAVA_HOME/bin/java" -cp "${candidate%/bin/interlis-validator}/lib/*" \
        tools/verification/ValidatorBenchmarkProbe.java jfr "$output"/*/*/run.jfr >> "$output/profile.tsv"
    if [ "$mode" = profile ] && [ "$baseline_tree" != "$candidate_tree" ]; then
        awk -F '\t' '
            BEGIN { print "cell\tB_bytes_per_object\tC_bytes_per_object\tB_peak_heap_at_gc_bytes\tC_peak_heap_at_gc_bytes" }
            NR > 1 {
                split($1, parts, "/")
                if (parts[2] == "1-B") {
                    allocation[parts[1]] = $4
                    heap[parts[1]] = $5
                } else {
                    printf "%s\t%s\t%s\t%s\t%s\n", parts[1], allocation[parts[1]], $4, heap[parts[1]], $5
                }
            }
        ' "$output/profile.tsv" > "$output/profile-comparison.tsv"
    fi
}

controls() {
    baseline_tree=$(cd "$1" && pwd)
    candidate_tree=$(cd "$2" && pwd)
    output="$root/$3"
    mkdir "$output"
    verify_inputs
    for version in 23 24; do
        awk '
            /[Tt][Ii][Dd]="item-2"/ { sub(/<sample>2[.]00</, "<sample>1.00<") }
            /[Tt][Ii][Dd]="item-3"/ { sub(/target-1-4/, "absent") }
            { print }
        ' "$inputs/scalar-$version/valid.xtf" > "$output/scalar-$version.xtf"
    done
    for scope in area surface; do
        # Replace the second boundary with the first one to make the surfaces overlap.
        awk '
            / TID="1"/ { first = 1; print; next }
            / TID="2"/ { second = 1; print; printf "%s", geometry; next }
            /<\/[^>]+[.]Object>/ { first = 0; second = 0; print; next }
            first { geometry = geometry $0 "\n" }
            !second { print }
        ' "$inputs/geometry/$scope.xtf" > "$output/$scope.xtf"
    done
    lanes="B C"
    if [ "$baseline_tree" = "$candidate_tree" ]; then lanes=B; fi
    for lane in $lanes; do
        tree=$baseline_tree
        if [ "$lane" = C ]; then tree=$candidate_tree; fi
        cli="$tree/interlis-validator-cli/build/install/interlis-validator/bin/interlis-validator"
        for control in scalar-23 scalar-24 area surface; do
            model_dir="$inputs/$control/models"
            case $control in area|surface) model_dir="$inputs/geometry/models";; esac
            exit_code=0
            set -- "$cli" --offline --repository "$model_dir" --storage memory --json "$output/$control.xtf"
            if [ -n "${VALIDATOR_BENCHMARK_PROCESS:-}" ]; then
                mkdir "$output/$control-$lane"
                set -- "$VALIDATOR_BENCHMARK_PROCESS" "$output/$control-$lane" "$timeout_seconds" "$@"
            fi
            "$@" > "$output/$control-$lane.json" || exit_code=$?
            [ "$exit_code" = 1 ]
        done
    done
    "$JAVA_HOME/bin/java" -cp "$candidate_tree/interlis-validator-cli/build/install/interlis-validator/lib/*" \
        tools/verification/ValidatorBenchmarkProbe.java controls "$output" "$lanes"
}

singlepass() (
    baseline_tree=$(cd "$1" && pwd)
    candidate_tree=$(cd "$2" && pwd)
    output="$root/$3"
    singlepass_pairs=${4:-2}
    singlepass_order=${5:-}
    mkdir "$output"
    verify_inputs
    for lane in B C; do
        tree=$baseline_tree
        if [ "$lane" = C ]; then tree=$candidate_tree; fi
        probe=tools/verification/ValidatorBenchmarkProbe.java
        if [ "$singlepass_order" = paired ]; then probe="$tree/$probe"; fi
        shasum -a 256 "$probe" > "$output/$lane-probe.sha256"
    done
    printf 'pair\tlane\tcommit\tversion\tnanoseconds\tallocated_bytes\tobjects\tviolations\tlocal_checks\n' \
        > "$output/runs.tsv"
    for version in 23 24; do
        for pair in $(seq "$singlepass_pairs"); do
            if [ "$baseline_tree" = "$candidate_tree" ] && [ "$singlepass_order" != paired ]; then
                order=B
            else case $((pair % 2)) in
                1) order="B C" ;;
                0) order="C B" ;;
            esac; fi
            for lane in $order; do
                tree=$baseline_tree
                if [ "$lane" = C ]; then tree=$candidate_tree; fi
                probe=tools/verification/ValidatorBenchmarkProbe.java
                if [ "$singlepass_order" = paired ]; then probe="$tree/$probe"; fi
                revision=$(git -C "$tree" rev-parse HEAD)
                # Same heap and GC flags as the CLI. Model and plan preparation precede the timer.
                set -- -Xms256m -Xmx2g -XX:+UseG1GC \
                    -cp "$tree/interlis-validator-cli/build/install/interlis-validator/lib/*" \
                    "$probe" "$version" "$inputs/scalar-$version/valid.xtf"
                sample="$output/$version-$pair-$lane"
                if [ "$singlepass_order" = reports ]; then set -- "$@" "$sample.report"; fi
                if [ -n "${VALIDATOR_BENCHMARK_PROCESS:-}" ]; then
                    mkdir "$sample"
                    set -- "$VALIDATOR_BENCHMARK_PROCESS" "$sample" "$timeout_seconds" java "$@"
                else
                    set -- perl -e 'alarm shift; exec @ARGV or die $!' "$timeout_seconds" "$JAVA_HOME/bin/java" "$@"
                fi
                printf '%s\n' "$@" > "$sample.command.txt"
                exit_code=0
                time=$("$@" 2> "$sample.stderr.log") || exit_code=$?
                if [ "$exit_code" != 0 ]; then
                    printf '%s\n' "$time" > "$sample.stdout.log"
                    printf 'Singlepass failed for %s (exit %s)\n' "$sample" "$exit_code" >&2
                    return "$exit_code"
                fi
                printf '%s\t%s\t%s\t%s\n' "$pair" "$lane" "$revision" "$time" >> "$output/runs.tsv"
                if [ "$singlepass_order" = reports ]; then
                    cmp "$output/$version-1-B.report" "$sample.report"
                fi
            done
        done
    done
    awk -F '\t' -v mode="$singlepass_order" 'NR > 1 {
        if (mode == "reports" && ($5 <= 0 || $6 <= 0 || $9 != 1740108)) exit 1
        if ($4 in checks && checks[$4] != $9) exit 1
        checks[$4] = $9
    }' "$output/runs.tsv"
)

case ${1:-} in
    prepare) shift; prepare "$@" ;;
    prepare-p2) prepare_p2 "$p2_inputs" p2-reference ;;
    prepare-p2-extra) prepare_p2 "$p2_extra_inputs" p2-extra "$inputs/scalar-24/valid.xtf" ;;
    main|p2-main|p3-main|p4-main|p6-baseline|p6-main|p6-screen|p6-errors|targeted|geology-rss|baseline|probe|profile|damaged|damaged-profile|p2-damaged|p2-frequent-24) run "$@" ;;
    controls) shift; controls "$@" ;;
    singlepass) shift; singlepass "$@" ;;
    *)
        printf '%s\n' "Usage: $0 prepare [prepared-real-input-directory]" \
            "       $0 prepare-p2|prepare-p2-extra" \
            "       $0 main|p2-main|p3-main|p4-main|geology-rss|damaged|damaged-profile|p2-damaged|p2-frequent-24 BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME" \
            "       $0 p6-baseline|p6-main|p6-screen|p6-errors BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME" \
            "       $0 targeted BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME 4|20 WORKLOAD/BACKEND..." \
            "       $0 baseline|probe|profile BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME [scalar|geometry|area|geology-rss|dataset|cores|reference-scalar|historical|p2-reference|all]" \
            "       $0 controls BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME" \
            "       $0 singlepass BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME [PAIRS]" \
            "Set VALIDATOR_BENCHMARK_ROOT to the absolute evidence directory when sharing it across worktrees." >&2
        exit 2 ;;
esac
