#!/bin/bash
# scripts/publish.sh <folder> [debug]: builds the app and puts it where a PipFlick server gives it to people:
# the folder "phone-app" inside the data folder of the server. The server notices by itself, nothing has to restart.
#
# The release needs a key of your own, and always the same one, or phones refuse the update:
#   KEYSTORE_FILE, KEYSTORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD
# LINK_HOST is the host whose https links open in the app, for example films.example.com
set -euo pipefail
cd "$(dirname "$0")/.."
folder=${1:?Which folder?}; type=${2:-release}
sdk=${ANDROID_HOME:?Where is the Android SDK?}; tools=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)
[ "$type" = debug ] || [ -n "${KEYSTORE_FILE:-}" ] || { echo "There is no key, see the top of this script"; exit 1; }

[ -n "${SKIP_BUILD:-}" ] || ./gradlew --console=plain -q "assembleProprietary$([ "$type" = debug ] && echo Debug || echo Release)"
apk=$(ls -t app/build/outputs/apk/proprietary/"$type"/*.apk | sed -n 1p)
badging=$("$tools/aapt2" dump badging "$apk" | sed -n 1p)
read_badge() { sed -E "s/.* $1='([^']*)'.*/\1/" <<< "$badging"; }
name=$(sed -E "s/^package: name='([^']*)'.*/\1/" <<< "$badging"); code=$(read_badge versionCode)
certificates=$("$tools/apksigner" verify --print-certs "$apk" | sed -nE 's/.*certificate SHA-256 digest: //p' | sort -u)

mkdir -p "$folder"
file="pipflick-$code.apk"
cp "$apk" "$folder/$file.new" && mv "$folder/$file.new" "$folder/$file"
python3 - "$folder" "$file" "$name" "$code" "$(read_badge versionName)" "$certificates" <<'PY'
import hashlib, json, os, pathlib, sys
folder, file, name, code, version, certificates = sys.argv[1:]
data = pathlib.Path(folder, file).read_bytes()
news = {p.stem: p.read_text('utf-8').strip() for p in sorted(pathlib.Path('whatsnew').glob('*.txt'))}
app = {'Version': version, 'VersionCode': int(code), 'Package': name, 'Sha256': hashlib.sha256(data).hexdigest(), 'WhatsNew': news}
fingerprints = [':'.join(c[i:i + 2] for i in range(0, len(c), 2)).upper() for c in certificates.split()]
new = pathlib.Path(folder, 'app.json.new')
new.write_text(json.dumps({'App': app, 'File': file, 'Certificates': fingerprints}, ensure_ascii=False, indent=2), 'utf-8')
os.replace(new, pathlib.Path(folder, 'app.json'))
print(f'{name} {version} ({code}), {len(data) // 1024 // 1024} MB')
PY
# The one before stays, for whoever is loading it right now
ls -t "$folder"/pipflick-*.apk | tail -n +3 | while read -r old; do rm "$old"; done
