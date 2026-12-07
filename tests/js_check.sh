#!/usr/bin/env bash
# 页面脚本语法检查：node 逐个解析 static/js 与已写好的页面脚本，不执行。
cd "$(dirname "$0")/../backend/src/main/webapp/static/js" || exit 1
fail=0
while IFS= read -r f; do
  if [ -s "$f" ] && ! node -e "new (require('vm').Script)(require('fs').readFileSync(process.argv[1],'utf8'))" "$f" 2>/tmp/sz-js-err.txt; then
    echo "SYNTAX ERROR: $f"; head -6 /tmp/sz-js-err.txt; fail=1
  fi
done < <(find . -name "*.js" -not -path "./vendor/*")
[ $fail -eq 0 ] && echo "JS SYNTAX OK"
exit $fail
