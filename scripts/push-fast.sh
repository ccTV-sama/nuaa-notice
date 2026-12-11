#!/usr/bin/env bash
# 推送加速（Git Bash / macOS / Linux）
#   ./scripts/push-fast.sh              # 调优 + 整理对象 + 推送
#   ./scripts/push-fast.sh --dry-run    # 只协商不上传
#   PROXY=http://127.0.0.1:15556 HTTP11=1 ./scripts/push-fast.sh
set -euo pipefail

REMOTE="${REMOTE:-origin}"
BRANCH="${BRANCH:-$(git rev-parse --abbrev-ref HEAD)}"
DRY="${1:-}"

cd "$(git rev-parse --show-toplevel)"

echo '==> 设置 git 传输参数'
git config http.postBuffer 524288000
git config http.maxRequestBuffer 100M
git config core.compression 9
git config pack.windowMemory 256m
git config pack.threads 0
git config push.default current
git config http.lowSpeedLimit 0
git config http.lowSpeedTime 999999
if [ -n "${HTTP11:-}" ]; then
  git config http.version HTTP/1.1
  echo '    http.version = HTTP/1.1'
fi
if [ -n "${PROXY:-}" ]; then
  git config http.proxy "$PROXY"
  echo "    http.proxy = $PROXY"
fi

echo '==> 整理对象库'
before=$(du -sb .git/objects 2>/dev/null | cut -f1 || echo 0)
git repack -adf --window=250 --depth=50 --quiet
after=$(du -sb .git/objects 2>/dev/null | cut -f1 || echo 0)
echo "    objects: ${before} B -> ${after} B"

echo "==> 检测远端 $REMOTE"
start=$(date +%s%3N)
git ls-remote --heads "$REMOTE" "$BRANCH" >/dev/null
end=$(date +%s%3N)
echo "    ls-remote 往返 $((end - start)) ms"

upstream="$REMOTE/$BRANCH"
if git rev-parse --verify --quiet "$upstream" >/dev/null; then
  echo "    待推送提交 $(git rev-list --count "$upstream..HEAD") 个，对象 $(git rev-list --objects "$upstream..HEAD" | wc -l | tr -d ' ') 个"
else
  echo "    远端还没有 $BRANCH 分支（将新建）"
fi

echo "==> 推送 $BRANCH -> $REMOTE"
args=(push --progress --porcelain)
[ "$DRY" = "--dry-run" ] && args+=(--dry-run)
args+=("$REMOTE" "refs/heads/$BRANCH")
start=$(date +%s%3N)
GIT_HTTP_LOW_SPEED_LIMIT=0 git "${args[@]}"
end=$(date +%s%3N)
echo "    耗时 $(( (end - start) / 1000 )) s"
