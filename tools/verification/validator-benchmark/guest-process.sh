#!/bin/bash
set -eu

sample=$1
seconds=$2
shift 2
store=/tmp/validator-store
mkdir "$store"
export TMPDIR=$store
command=("$@")
for ((index=0; index < ${#command[@]}; index++)); do
    if [[ ${command[index]} == --temp-dir ]]; then
        ((index += 1))
        command[index]=$store
    fi
done
cgroup_snapshot() {
    for filename in cpu.max cpu.stat cpuset.cpus.effective memory.max memory.swap.max memory.peak memory.events memory.stat memory.swap.current io.stat; do
        printf '[%s]\n' "$filename"
        cat "/sys/fs/cgroup/$filename" || return
    done
}
{
    printf 'store=%s\n' "$store"
    printf 'store_fstype=%s\n' "$(stat -f -c %T "$store")"
    printf 'working_directory=%s\n' "$PWD"
    printf 'store_observation=%s\n' "$VALIDATOR_BENCHMARK_OBSERVE_STORE"
    printf '%q\n' "${command[@]}"
} > "$sample/guest-command.txt"
cgroup_snapshot > "$sample/cgroup-before.txt"
if [[ $VALIDATOR_BENCHMARK_OBSERVE_STORE == 1 ]]; then
    python3 "$(dirname "$0")/sample-store.py" "$store" > /tmp/store-observations.tsv &
    observer=$!
fi
exit_code=0
/usr/bin/time --quiet -f 'real %e\nrss_kib %M' -o "$sample/time.txt" \
    perl -e 'alarm shift; exec @ARGV or die $!' "$seconds" "${command[@]}" || exit_code=$?
if [[ $VALIDATOR_BENCHMARK_OBSERVE_STORE == 1 ]]; then
    kill "$observer" 2>/dev/null || :
    wait "$observer" || :
    mv /tmp/store-observations.tsv "$sample/store-observations.tsv"
fi
cgroup_snapshot > "$sample/cgroup-after.txt"
if rmdir "$store"; then
    printf 'cleaned=true\n' > "$sample/cleanup.txt"
else
    {
        printf 'cleaned=false\noriginal_exit=%s\n' "$exit_code"
        ls -la "$store"
    } > "$sample/cleanup.txt"
    exit 125
fi
exit "$exit_code"
