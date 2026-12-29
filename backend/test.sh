#!/usr/bin/env sh
# Compiles the backend with its tests and runs them. Uses temporary folders only.
set -e
cd "$(dirname "$0")"
rm -rf out-test
mkdir -p out-test
javac --release 17 -encoding UTF-8 -d out-test $(find src test -name '*.java')
java --add-opens=java.base/sun.nio.ch=ALL-UNNAMED -Dstdout.encoding=UTF-8 -cp out-test com.eventalpha.BackendTests
