#!/bin/sh
set -eu

# Start a fresh cgroup for each offline process. Time excludes container startup.
here=$(CDPATH='' cd "$(dirname "$0")" && pwd -P)
root=$(CDPATH='' cd "${VALIDATOR_BENCHMARK_ROOT:?Set VALIDATOR_BENCHMARK_ROOT}" && pwd -P)
sample=$(CDPATH='' cd "$1" && pwd -P)
seconds=$2
shift 2
case "$sample/" in
    "$root/"*) ;;
    *) echo "Sample must be under VALIDATOR_BENCHMARK_ROOT" >&2; exit 2 ;;
esac
for file in time.txt cgroup-before.txt cgroup-after.txt cleanup.txt guest-command.txt; do
    if [ -e "$sample/$file" ]; then
        echo "Existing sample evidence: $sample/$file" >&2
        exit 2
    fi
done

workdir=$(pwd -P)
checkout=$(git -C "$here" rev-parse --show-toplevel)
image=${VALIDATOR_BENCHMARK_IMAGE:-sha256:58fd7a206bdb9a3ff91032699b083f8943b71d7bdd2698cfbd2e04f538f1b8d4}
set -- --workdir "$workdir" \
    --env "VALIDATOR_BENCHMARK_OBSERVE_STORE=${VALIDATOR_BENCHMARK_OBSERVE_STORE:-0}" \
    --env LC_ALL=C --env TZ=UTC --env 'JAVA_OPTS=-Xms256m -Xmx2g -XX:+UseG1GC' \
    --entrypoint /bin/bash "$image" "$here/guest-process.sh" "$sample" "$seconds" "$@"
# Paths are preserved in the guest. Additional product worktrees are mounted read-only.
mounts="$checkout:${VALIDATOR_BENCHMARK_WORKTREES:-}"
mounted=":$root:"
case "$workdir/" in
    "$checkout/"*|"$root/"*) ;;
    *) mounts="$workdir:$mounts" ;;
esac
while [ -n "$mounts" ]; do
    directory=${mounts%%:*}
    case "$mounts" in *:*) mounts=${mounts#*:} ;; *) mounts= ;; esac
    [ -n "$directory" ] || continue
    directory=$(CDPATH='' cd "$directory" && pwd -P)
    case "$directory/" in "$root/"*) continue ;; esac
    case "$mounted" in *":$directory:"*) continue ;; esac
    mounted="$mounted$directory:"
    set -- --mount "type=bind,source=$directory,target=$directory,readonly" "$@"
done
set -- run --rm --pull=never --platform "${VALIDATOR_BENCHMARK_PLATFORM:-linux/arm64}" \
    --network none --cpus 4 --cpuset-cpus 0-3 --memory 4g --memory-swap 4g \
    --mount "type=bind,source=$root,target=$root" "$@"
if [ -n "${VALIDATOR_BENCHMARK_DOCKER_CONTEXT:-}" ]; then
    set -- --context "$VALIDATOR_BENCHMARK_DOCKER_CONTEXT" "$@"
fi
exec docker "$@"
