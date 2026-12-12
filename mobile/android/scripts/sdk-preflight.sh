#!/usr/bin/env bash
# Check the MSA Linux Android toolchain before running Gradle. No downloads by default.
set -euo pipefail
mode=${1:---check}
[[ $# -le 1 && ( "$mode" == --check || "$mode" == --install ) ]] || { echo 'Usage: sdk-preflight.sh [--check|--install]' >&2; exit 2; }
fail() { echo "MSA PREFLIGHT FAIL: $*" >&2; exit 1; }
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[[ -n "$sdk" && -d "$sdk" ]] || fail 'Android SDK root missing'
if [[ -n ${ANDROID_HOME:-} && -n ${ANDROID_SDK_ROOT:-} && $(realpath "$ANDROID_HOME") != $(realpath "$ANDROID_SDK_ROOT") ]]; then fail 'Android SDK roots disagree'; fi
manager="$sdk/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$manager" ]]; then
  manager=''
  for candidate in "$sdk"/cmdline-tools/*/bin/sdkmanager; do
    if [[ -x "$candidate" ]]; then manager=$candidate; break; fi
  done
fi
[[ -n "$manager" && -x "$manager" ]] || fail 'sdkmanager missing in selected SDK'
ndk="$sdk/ndk/29.0.14206865"
bt="$sdk/build-tools/36.0.0"
cm="$sdk/cmake/3.31.6/bin"
clang="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android33-clang++"
missing=()
[[ -f "$sdk/platforms/android-36/android.jar" ]] || missing+=('platforms;android-36')
[[ -x "$sdk/platform-tools/adb" ]] || missing+=('platform-tools')
[[ -x "$bt/apksigner" && -x "$bt/zipalign" && -x "$bt/aapt2" ]] || missing+=('build-tools;36.0.0')
[[ -x "$clang" && -f "$ndk/source.properties" ]] || missing+=('ndk;29.0.14206865')
[[ -x "$cm/cmake" && -x "$cm/ninja" ]] || missing+=('cmake;3.31.6')
if (( ${#missing[@]} )); then
  printf 'Missing package: %s\n' "${missing[@]}"
  [[ "$mode" == --install ]] || fail 'required packages absent'
  # GitHub-hosted runner provisioning only; licenses must already be accepted.
  "$manager" --sdk_root="$sdk" --channel=0 --install "${missing[@]}"
  exec bash "$0" --check
fi
grep -Eq '^Pkg\.Revision[[:space:]]*=[[:space:]]*29\.0\.14206865[[:space:]]*$' "$ndk/source.properties" || fail 'NDK revision mismatch'
command -v java >/dev/null || fail 'JDK unavailable'
command -v gradle >/dev/null || fail 'Gradle unavailable'
java -version 2>&1 | tee /dev/stderr | grep -Eq 'version "17([."-])' || fail 'JDK 17 required'
gradle --version | tee /dev/stderr | grep -Eq '^Gradle 8\.13$' || fail 'Gradle 8.13 required'
"$manager" --version
"$cm/cmake" --version
"$cm/ninja" --version
"$clang" --version
# A real cross-compile probe, not merely executable discovery.
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
printf '#include <string>\nextern "C" int msa_probe(){return int(std::string("MSA").size());}\n' > "$tmp/probe.cpp"
"$clang" -std=c++17 -fPIC -shared "$tmp/probe.cpp" -o "$tmp/probe.so"
readelf -hW "$tmp/probe.so" | grep -Eq 'Machine:.*AArch64' || fail 'compiler output is not AArch64'
echo 'MSA PREFLIGHT PASS: pinned tools and ARM64 link probe'
