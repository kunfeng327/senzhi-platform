#!/usr/bin/env bash
# 模块级编译检查：只编译指定包及其依赖的公共包，输出到独立临时目录，
# 多个模块同时检查时不会互相覆盖。用法：bash tests/javac-check.sh identify
# 说明：项目路径含中文时，javac 的参数需通过 UTF-8 编码的参数文件传入。
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MOD="${1:?用法: bash tests/javac-check.sh <包名>}"
OUT="$(cygpath -m "${TMPDIR:-/tmp}")/sz-javac-$MOD"
LOG="$OUT.log"
rm -rf "$OUT"
mkdir -p "$OUT"
export SZ_ROOT="$(cygpath -m "$ROOT")" SZ_MOD="$MOD" SZ_OUT="$OUT"
python - <<'PY' > /dev/null
import io, os, pathlib
root, mod, out = os.environ['SZ_ROOT'], os.environ['SZ_MOD'], os.environ['SZ_OUT']
deps = io.open(root + '/deploy/classpath.txt', encoding='utf-8').read().strip().replace(chr(92), '/')
cp = root + '/backend/target/classes;' + deps
files = []
for pkg in (mod, 'common', 'auth', 'species'):
    files += [p.as_posix() for p in pathlib.Path(root, 'backend/src/main/java/com/senzhi', pkg).rglob('*.java')]
argfile = pathlib.Path(out, 'sources.txt')
argfile.write_text('\n'.join(['-encoding UTF-8', '-nowarn', '-d "' + out + '"', '-cp "' + cp + '"'] + ['"' + f + '"' for f in files]), encoding='utf-8')
PY
javac "@$OUT/sources.txt" > "$LOG" 2>&1
if grep -q "错误\|error:" "$LOG"; then
  echo "COMPILE FAILED ($MOD):"
  grep -v "JAVA_TOOL_OPTIONS" "$LOG" | grep -v "^注: \|^Note: " | head -40
  exit 1
else
  echo "COMPILE OK ($MOD)"
  exit 0
fi
