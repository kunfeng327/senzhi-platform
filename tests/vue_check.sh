#!/usr/bin/env bash
# 移动端页面脚本语法检查：把每个 .vue 的 <script> 内容取出后用 node 做语法检查（不执行）。
cd "$(dirname "$0")/../mobile" || exit 1
OUT="$(cygpath -m "${TMPDIR:-/tmp}")/sz-vue-check"
rm -rf "$OUT"; mkdir -p "$OUT"
fail=0
while IFS= read -r f; do
  rel="${f#./}"
  name="$(echo "$rel" | tr '/' '_').mjs"
  python -c "
import io, re, sys
s = io.open(sys.argv[1], encoding='utf-8').read()
m = re.search(r'<script[^>]*>(.*?)</script>', s, re.S)
# 条件编译标记在语法上是注释，不影响解析
io.open(sys.argv[2], 'w', encoding='utf-8').write(m.group(1) if m else '')
" "$f" "$OUT/$name"
  if ! node --check "$OUT/$name" 2>"$OUT/err.txt"; then
    echo "SYNTAX ERROR: $rel"; grep -v "^$" "$OUT/err.txt" | head -8; fail=1
  fi
done < <(find pages components -name "*.vue")
[ $fail -eq 0 ] && echo "VUE SCRIPT SYNTAX OK ($(find pages components -name '*.vue' | wc -l) files)"
exit $fail
