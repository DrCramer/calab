#!/usr/bin/env bash
# Run from the repository root under Xvfb on an isolated Linux runner.
set -euo pipefail
cd apps/desktop/dist-release
app="Calab-${VERSION:?}-x86_64.AppImage"
deb="calab_${VERSION}_amd64.deb"
test -x "$app"
test "$(dpkg-deb -f "$deb" Package)" = calab
test "$(dpkg-deb -f "$deb" Version)" = "$VERSION"
test "$(dpkg-deb -f "$deb" Architecture)" = amd64

/usr/bin/python3 - "$app" "$deb" <<'PY'
import base64, hashlib, os, pathlib, sys, yaml

app, deb = sys.argv[1:]
feed = yaml.safe_load(pathlib.Path("latest-linux.yml").read_text())
assert feed["version"] == os.environ["VERSION"] and feed["path"] == app
for entry in feed["files"]:
    name = entry["url"]
    assert name in (app, deb), name
    path = pathlib.Path(name)
    assert entry["size"] == path.stat().st_size
    digest = hashlib.sha512()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    assert entry["sha512"] == base64.b64encode(digest.digest()).decode()
assert any(x["url"] == app and x["sha512"] == feed["sha512"] for x in feed["files"])
PY

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Extract without FUSE or system installation. Run the actual packaged binaries.
image="$PWD/$app"
(cd "$tmp" && "$image" --appimage-extract >/dev/null)
dpkg-deb -x "$deb" "$tmp/deb"
smoke() (
  local dir=$1
  export XDG_CONFIG_HOME="$tmp/config-$2"
  for file in LICENSE NOTICE COMMERCIAL-LICENSE.md THIRD-PARTY-NOTICES.txt; do
    test -s "$dir/resources/$file"
  done
  "$dir/calab" --disable-gpu --mute-audio >"$tmp/$2.log" 2>&1 &
  pid=$!
  trap 'kill "$pid" 2>/dev/null || true; wait "$pid" || true' EXIT
  for _ in {1..30}; do
    kill -0 "$pid" || { tail -30 "$tmp/$2.log"; exit 1; }
    if xwininfo -root -tree | grep '"Calab"' >/dev/null; then break; fi
    sleep 1
  done
  sleep 5
  kill -0 "$pid"
  xwininfo -root -tree | grep '"Calab"' >/dev/null
  jq -e --arg origin "$MAIN_VITE_DEFAULT_SERVER_URL" --arg feed "$MAIN_VITE_UPDATE_FEED" '
    .serverUrl == $origin and .updateUrl == $feed and .updateChannel == "github" and
    .autoUpdate and .autoCheckUpdates and .autostart and .closeToTray and .trayHintShown
  ' "$XDG_CONFIG_HOME/Calaba/settings.json"
  echo "$2 first launch and self-hosted defaults verified"
)
APPIMAGE="$image" smoke "$tmp/squashfs-root" AppImage
smoke "$tmp/deb/opt/Calab" deb
sha256sum "$app" "$deb" latest-linux.yml > SHA256SUMS-linux.txt
