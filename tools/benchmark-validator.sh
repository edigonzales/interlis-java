#!/bin/sh
set -eu

cd "$(dirname "$0")/.."
root="$PWD/build/validator-benchmark"
inputs="$root/continue-inputs"
export LC_ALL=C TZ=UTC
export JAVA_OPTS="-Xms256m -Xmx2g -XX:+UseG1GC"
unset JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS INTERLIS_VALIDATOR_OPTS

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
    (
        cd "$temporary"
        find . -type f | sort | while IFS= read -r file; do
            shasum -a 256 "$file"
        done
    ) > "$root/continue-inputs.sha256"
    mv "$temporary" "$inputs"
    trap - EXIT
}

measure() {
    lane=$1
    executable=$2
    revision=$3
    sample="$output/$workload-$backend/$pair-$lane"
    mkdir -p "$sample/temp" || exit 1
    directory="$inputs/$workload"
    set -- --offline --repository "$directory/models" --storage "$backend" --json --max-diagnostics 16
    if [ "$backend" != memory ]; then set -- "$@" --temp-dir "$sample/temp"; fi
    case $workload in
        scalar-*) set -- "$@" "$directory/${values:-valid}.xtf" ;;
        geometry)
            set -- "$@" --model Fruchtfolgeflaechen_LV95_V1 --model Fruchtfolgeflaechen_LV03_V1 \
                --model AreaBoundaryRadius --model SurfaceArcBoundary \
                "$directory/fff-ag.xtf" "$directory/${area:-area}.xtf" "$directory/surface.xtf" ;;
        *) set -- "$@" "$directory/data.xtf" ;;
    esac
    if [ "$mode" = profile ] || [ "$mode" = damaged-profile ]; then
        INTERLIS_VALIDATOR_OPTS="-XX:StartFlightRecording=settings=profile,filename=$sample/run.jfr,dumponexit=true"
        export INTERLIS_VALIDATOR_OPTS
        # Keep JFR startup output out of the JSON report.
        INTERLIS_VALIDATOR_OPTS="$INTERLIS_VALIDATOR_OPTS -Xlog:jfr+startup=off"
    fi
    printf '%s\n' "$executable" "$@" > "$sample/command.txt" || exit 1
    exit_code=0
    if [ "$os" = Darwin ]; then
        /usr/bin/time -lp -o "$sample/time.txt" "$executable" "$@" \
            > "$sample/report.json" 2> "$sample/stderr.log" || exit_code=$?
        rss=$(awk '/maximum resident set size$/ { print $1 }' "$sample/time.txt")
    else
        /usr/bin/time -f 'real %e\nrss_kib %M' -o "$sample/time.txt" "$executable" "$@" \
            > "$sample/report.json" 2> "$sample/stderr.log" || exit_code=$?
        rss=$(awk '/^rss_kib / { printf "%.0f\n", $2 * 1024 }' "$sample/time.txt")
    fi
    elapsed=$(awk '/^real / { print $2 }' "$sample/time.txt")
    cleaned=true
    if ! rmdir "$sample/temp"; then cleaned=false; fi
    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' \
        "$workload" "$backend" "$pair" "$lane" "$revision" "$elapsed" "$rss" "$exit_code" "$cleaned" \
        "$expected_exit" "$expected_objects" "$expected_violations" "${values:-${area:-}}" >> "$output/timing.tsv"

}

cell() {
    workload=$1 backend=$2 expected_objects=$3 expected_exit=0 expected_violations=0 values= area=
    printf '%s / %s\n' "$workload" "$backend" >&2
    for pair in $(seq "$pairs"); do
        if [ "$((pair % 2))" = 1 ]; then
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
    git -C "$baseline_tree" diff --quiet HEAD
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
        printf 'Baseline: %s (%s)\nCandidate: %s (%s)\nJAVA_OPTS=%s\n' \
            "$baseline_sha" "$baseline_tree" "$candidate_sha" "$candidate_tree" "$JAVA_OPTS"
        "${JAVA_HOME:?Set JAVA_HOME to Java 25}/bin/java" -XshowSettings:properties -version 2>&1 \
            | awk '/java.home =|java.runtime.version =|java.vendor =|vm version/'
    } > "$output/environment.txt"
    if [ "$mode" != probe ]; then
        (cd "$inputs" && shasum -c "$root/continue-inputs.sha256") > "$output/inputs-check.txt"
        git -C "$candidate_tree" diff --quiet HEAD
    fi
    if [ "$mode" = probe ]; then
        git -C "$candidate_tree" status --porcelain > "$output/candidate-status.txt"
        git -C "$candidate_tree" diff --binary HEAD > "$output/candidate.diff"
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
        main) pairs=22 ;;
        probe) pairs=2 ;;
        profile) pairs=1 ;;
        damaged|damaged-profile)
            backend=memory expected_exit=1
            workload=scalar-23 expected_objects=60036
            pair=1 values=mixed expected_violations=3
            measure C "$candidate" "$candidate_sha"
            pair=2 values=frequent expected_violations=30000
            measure C "$candidate" "$candidate_sha"
            workload=geometry expected_objects=2005
            pair=1 values= area=area-damaged expected_violations=2
            measure C "$candidate" "$candidate_sha"
            verify_reports
            if [ "$mode" = damaged-profile ]; then summarize_recordings; fi
            return ;;
    esac
    selection=all
    if [ "$mode" = probe ]; then selection=${5:-all}; fi
    case $selection in
        scalar)
            cell scalar-23 memory 60036
            cell scalar-24 memory 60036 ;;
        geometry) cell geometry memory 2005 ;;
        all)
            for backend in memory mvstore file-pool; do
                cell scalar-23 "$backend" 60036
                cell scalar-24 "$backend" 60036
                cell geometry "$backend" 2005
            done
            for backend in mvstore file-pool; do
                cell so-buildings "$backend" 112210
                cell so-geology "$backend" 15195
            done ;;
        *) printf 'Unknown probe selection %s\n' "$selection" >&2; exit 2 ;;
    esac
    failed=0
    verify_reports || failed=1
    if [ "$mode" = profile ]; then summarize_recordings; fi
    if [ "$mode" = main ]; then
        awk -F '\t' '
            NR > 1 {
                cell = $1 " / " $2
                if (!seen[cell]++) order[++cells] = cell
                if ($12 != "true" || ++rows[cell,$3,$4] != 1 || $3 < 1 || $3 > 22 || $4 !~ /^[BC]$/) failed[cell] = 1
                side[cell,$3,$4] = $6
                rss[cell,$3,$4] = $7
            }
            END {
                print "| Workload / Storage | R | L | U | Time decision | Mean peak RSS B MiB | Mean peak RSS C MiB |"
                print "| --- | ---: | ---: | ---: | --- | ---: | ---: |"
                if (cells != 13) { print "Incomplete matrix: " cells " of 13 cells"; status = 1 }
                for (k = 1; k <= cells; k++) {
                    cell = order[k]
                    for (i = 1; i <= 22; i++) {
                        if (rows[cell,i,"B"] != 1 || rows[cell,i,"C"] != 1) failed[cell] = 1
                    }
                    if (failed[cell]) {
                        printf "| %s | — | — | — | Failed or incomplete run | — | — |\n", cell
                        status = 1
                        continue
                    }
                    sum = 0; squares = 0; bRss = 0; cRss = 0
                    for (i = 3; i <= 22; i++) {
                        z[i] = log(side[cell,i,"C"] / side[cell,i,"B"])
                        sum += z[i]
                        bRss += rss[cell,i,"B"]
                        cRss += rss[cell,i,"C"]
                    }
                    mean = sum / 20
                    for (i = 3; i <= 22; i++) squares += (z[i] - mean)^2
                    margin = 2.093024054408263 * sqrt(squares / 19 / 20)
                    ratio = exp(mean); lower = exp(mean - margin); upper = exp(mean + margin)
                    decision = upper <= 1 && ratio <= 1 ? "Passed" : lower > 1 ? "Regression" : "Inconclusive"
                    if (decision != "Passed") status = 1
                    printf "| %s | %.9f | %.9f | %.9f | %s | %.1f | %.1f |\n", \
                        cell, ratio, lower, upper, decision, bRss / 20 / 1048576, cRss / 20 / 1048576
                }
                exit status
            }
        ' "$output/runs.tsv" > "$output/results.md" || failed=1
    fi
    return "$failed"
}

verify_reports() {
    "$JAVA_HOME/bin/java" -cp "${candidate%/bin/interlis-validator}/lib/*" \
        tools/verification/ValidatorBenchmarkProbe.java reports "$output" > "$output/runs.tsv"
}

summarize_recordings() {
    printf 'sample\tobjects\tallocation_estimated_bytes\tallocation_estimated_bytes_per_object\tpeak_heap_observed_at_gc_bytes\tcollections\tgc_pause_ns\tgc_cpu_ns\tthrowables_sampled\n' \
        > "$output/profile.tsv"
    "$JAVA_HOME/bin/java" -cp "${candidate%/bin/interlis-validator}/lib/*" \
        tools/verification/ValidatorBenchmarkProbe.java jfr "$output"/*/*/run.jfr >> "$output/profile.tsv"
    if [ "$mode" = profile ]; then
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
    for lane in B C; do
        tree=$baseline_tree
        if [ "$lane" = C ]; then tree=$candidate_tree; fi
        cli="$tree/interlis-validator-cli/build/install/interlis-validator/bin/interlis-validator"
        for control in scalar-23 scalar-24 area surface; do
            model_dir="$inputs/$control/models"
            case $control in area|surface) model_dir="$inputs/geometry/models";; esac
            exit_code=0
            "$cli" --offline --repository "$model_dir" --storage memory --json "$output/$control.xtf" \
                > "$output/$control-$lane.json" || exit_code=$?
            [ "$exit_code" = 1 ]
        done
    done
    "$JAVA_HOME/bin/java" -cp "$candidate_tree/interlis-validator-cli/build/install/interlis-validator/lib/*" \
        tools/verification/ValidatorBenchmarkProbe.java controls "$output"
}

singlepass() {
    baseline_tree=$(cd "$1" && pwd)
    candidate_tree=$(cd "$2" && pwd)
    output="$root/$3"
    mkdir "$output"
    printf 'pair\tlane\tcommit\tversion\tnanoseconds\tallocated_bytes\tobjects\tviolations\tlocal_checks\n' \
        > "$output/runs.tsv"
    for version in 23 24; do
        for pair in $(seq "${4:-2}"); do
            case $((pair % 2)) in
                1) order="B C" ;;
                0) order="C B" ;;
            esac
            for lane in $order; do
                tree=$baseline_tree
                if [ "$lane" = C ]; then tree=$candidate_tree; fi
                revision=$(git -C "$tree" rev-parse HEAD)
                # Same heap and GC flags as the CLI. Model and plan preparation precede the timer.
                time=$("$JAVA_HOME/bin/java" -Xms256m -Xmx2g -XX:+UseG1GC \
                    -cp "$tree/interlis-validator-cli/build/install/interlis-validator/lib/*" \
                    tools/verification/ValidatorBenchmarkProbe.java "$version" "$inputs/scalar-$version/valid.xtf")
                printf '%s\t%s\t%s\t%s\n' "$pair" "$lane" "$revision" "$time" >> "$output/runs.tsv"
            done
        done
    done
}

case ${1:-} in
    prepare) shift; prepare "$@" ;;
    main|probe|profile|damaged|damaged-profile) run "$@" ;;
    controls) shift; controls "$@" ;;
    singlepass) shift; singlepass "$@" ;;
    *)
        printf '%s\n' "Usage: $0 prepare [prepared-real-input-directory]" \
            "       $0 main|profile|damaged|damaged-profile BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME" \
            "       $0 probe BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME [scalar|geometry]" \
            "       $0 controls BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME" \
            "       $0 singlepass BASELINE_TREE CANDIDATE_TREE OUTPUT_NAME [PAIRS]" >&2
        exit 2 ;;
esac
