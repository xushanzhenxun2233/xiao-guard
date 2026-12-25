#!/bin/bash
# 下载 libxposed API 102 编译期依赖，并解出 classes.jar 到 xsim/lib/api102/classes.jar
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/xsim/lib/api102"
mkdir -p "$OUT"
URL="https://maven.aliyun.com/repository/public/io/github/libxposed/api/102.0.0/api-102.0.0.aar"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
echo "downloading $URL"
curl -fL "$URL" -o "$TMP/api.aar"
unzip -p "$TMP/api.aar" classes.jar > "$OUT/classes.jar"
ls -la "$OUT/classes.jar"
echo "OK: $OUT/classes.jar"
