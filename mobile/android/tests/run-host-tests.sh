#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac --release 17 -d "$tmp" app/src/main/java/com/ifxhelper/msa/RuntimePolicy.java tests/RuntimePolicyTest.java
java -cp "$tmp" com.ifxhelper.msa.RuntimePolicyTest

c++ -std=c++17 -Wall -Wextra -Werror -fsanitize=undefined -I app/src/main/cpp tests/prefix_test.cpp -o "$tmp/prefix-test"
"$tmp/prefix-test"
