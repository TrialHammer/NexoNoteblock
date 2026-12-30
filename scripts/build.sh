#!/usr/bin/env bash
set -euo pipefail

root_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
paper_api_version=${PAPER_API_VERSION:-26.3}
case "$paper_api_version" in
  1.21.*) default_coord="${paper_api_version}-R0.1-SNAPSHOT" ;;
  26.3) default_coord="26.3.build.259-stable" ;;
  26.4.1) default_coord="26.4.1.build.76-alpha" ;;
  *) default_coord="${PAPER_API_COORD:?Set PAPER_API_COORD for this Paper version}" ;;
esac
paper_api_coord=${PAPER_API_COORD:-$default_coord}

output=${1:-"${root_dir}/dist/NexoNoteblock-1.0.0-${paper_api_version}.jar"}
"$root_dir/gradlew" -p "$root_dir" -PpaperVersion="$paper_api_coord" test build
mkdir -p "$(dirname "$output")"
cp "$root_dir/build/libs/NexoNoteblock-1.0.0-${paper_api_version}.jar" "$output"
printf 'Built %s for Paper %s.\n' "$output" "$paper_api_version"
