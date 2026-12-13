#!/usr/bin/env bash
# Build the signed release APKs, publish a GitHub Release, then update update.json.
# Usage:
#   tools/publish_release.sh "release notes"          # bump versionCode + patch version
#   tools/publish_release.sh --no-bump "release notes" # publish current version
set -euo pipefail

cd "$(dirname "$0")/.."
REPO="ikun5200/SquareBrowser"

BUMP=1
if [ "${1:-}" = "--no-bump" ]; then
  BUMP=0
  shift
fi
NOTES="${1:-稳定性改进。}"

if [ -n "$(git status --porcelain)" ]; then
  echo "工作区不干净，请先提交或清理改动。" >&2
  git status --short >&2
  exit 1
fi

if [ "$BUMP" = "1" ]; then
  python3 - <<'PY'
import re
p = 'app/build.gradle'
s = open(p).read()
code = int(re.search(r'versionCode\s+(\d+)', s).group(1)) + 1
name = re.search(r'versionName\s+"([^"]+)"', s).group(1)
parts = name.split('.')
parts[-1] = str(int(parts[-1]) + 1)
name = '.'.join(parts)
s = re.sub(r'versionCode\s+\d+', f'versionCode {code}', s)
s = re.sub(r'versionName\s+"[^"]+"', f'versionName "{name}"', s)
open(p, 'w').write(s)
print(f'{code} {name}')
PY
fi

CODE=$(grep -Eo 'versionCode[[:space:]]+[0-9]+' app/build.gradle | awk '{print $2}')
NAME=$(grep -Eo 'versionName[[:space:]]+"[^"]+"' app/build.gradle | cut -d'"' -f2)
TAG="v${NAME}"
if gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
  echo "Release $TAG 已存在；请提升版本号或使用 --no-bump 前先删除旧 Release。" >&2
  exit 1
fi

echo "==> 构建 $NAME ($CODE)"
JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}" \
  ./gradlew --no-daemon :app:assembleRelease

SRC=app/build/outputs/apk/release
A64="SquareBrowser-${NAME}-arm64-v8a.apk"
A32="SquareBrowser-${NAME}-armeabi-v7a.apk"
mkdir -p dist/releases
cp "$SRC/app-arm64-v8a-release.apk" "dist/releases/$A64"
cp "$SRC/app-armeabi-v7a-release.apk" "dist/releases/$A32"

git add app/build.gradle
if ! git diff --cached --quiet; then
  git commit -m "Release $NAME ($CODE)"
  git push origin HEAD:main
fi

echo "==> 创建 GitHub Release $TAG"
gh release create "$TAG" --repo "$REPO" --title "$NAME" --notes "$NOTES"
RID=$(gh release view "$TAG" --repo "$REPO" --json databaseId --jq .databaseId)
TOKEN=$(gh auth token)
for FILE in "dist/releases/$A64" "dist/releases/$A32"; do
  ASSET=$(basename "$FILE")
  echo "==> 上传 $ASSET"
  curl -fsS --http1.1 --retry 5 --retry-all-errors --max-time 1800 -X POST \
    -H "Authorization: token $TOKEN" \
    -H 'Content-Type: application/octet-stream' \
    --data-binary @"$FILE" \
    "https://uploads.github.com/repos/$REPO/releases/$RID/assets?name=$ASSET" \
    | python3 -c 'import json,sys; d=json.load(sys.stdin); assert d.get("state")=="uploaded", d; print(d["size"])'
done

python3 - "$CODE" "$NAME" "$NOTES" "$A64" "$A32" <<'PY'
import hashlib, json, os, sys
code, name, notes, a64, a32 = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5]
def item(filename):
    path = os.path.join('dist', 'releases', filename)
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            h.update(chunk)
    return {
        'url': f'https://github.com/ikun5200/SquareBrowser/releases/download/v{name}/{filename}',
        'sha256': h.hexdigest(),
        'size': os.path.getsize(path),
    }
data = {
    'versionCode': int(code),
    'versionName': name,
    'notes': notes,
    'apks': {
        'arm64-v8a': item(a64),
        'armeabi-v7a': item(a32),
    },
}
with open('update.json', 'w') as f:
    json.dump(data, f, ensure_ascii=False, indent=2)
    f.write('\n')
print(json.dumps(data, ensure_ascii=False, indent=2))
PY

git add update.json
git commit -m "Update manifest for $NAME"
git push origin HEAD:main
echo "==> 已发布 ${TAG}: https://github.com/$REPO/releases/tag/$TAG"
