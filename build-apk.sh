#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

echo "=========================================="
echo "  Rafiqul Islam - APK Builder"
echo "=========================================="

if ! command -v java >/dev/null 2>&1; then
  echo "[ERROR] Java (JDK 17 or 21) was not found in PATH."
  echo "Please install JDK 17/21 or Android Studio, then run: bash build-apk.sh"
  exit 1
fi

if [ ! -f "debug.keystore" ] && [ -f "debug.keystore.base64" ]; then
  echo "Restoring debug.keystore from debug.keystore.base64..."
  if base64 -d debug.keystore.base64 > debug.keystore 2>/dev/null; then
    :
  else
    base64 -D -i debug.keystore.base64 -o debug.keystore
  fi
fi

if [ ! -f ".env" ]; then
  if [ -f ".env.example" ]; then
    cp ".env.example" ".env"
  else
    touch ".env"
  fi
fi

if [ ! -f "app/google-services.json" ] && command -v python3 >/dev/null 2>&1; then
  python3 - <<'PY'
import base64, glob, json, os, re

target_pkg = "com.aistudio.hisabkhata.rkxmzp"
gs_path = "app/google-services.json"
api_key = (os.environ.get("FIREBASE_API_KEY") or os.environ.get("GOOGLE_API_KEY") or "").strip()
project_id = "gen-lang-client-0295774042"
project_number = "634436296331"
storage_bucket = "gen-lang-client-0295774042.firebasestorage.app"

def extract_from_text(text: str) -> str:
    m = re.search(r"apiKey\s*:\s*atob\(\s*['\"]([A-Za-z0-9+/=]+)['\"]\s*\)", text)
    if m:
        return base64.b64decode(m.group(1)).decode("utf-8").strip()
    m2 = re.search(r"apiKey\s*:\s*['\"]([^'\"]+)['\"]", text)
    if m2 and len(m2.group(1).strip()) > 15:
        return m2.group(1).strip()
    return ""

if not api_key and os.path.isfile("web/src/services/cloudSync.ts"):
    with open("web/src/services/cloudSync.ts", "r", encoding="utf-8") as f:
        ts_src = f.read()
    api_key = extract_from_text(ts_src)

if not api_key:
    for js_path in sorted(glob.glob("docs/assets/*.js") + glob.glob("app/src/main/assets/web/assets/*.js")):
        try:
            with open(js_path, "r", encoding="utf-8", errors="ignore") as f:
                js_src = f.read()
            if project_id in js_src:
                api_key = extract_from_text(js_src)
                if api_key:
                    break
        except Exception:
            pass

if api_key:
    payload = {
        "project_info": {
            "project_number": project_number,
            "project_id": project_id,
            "storage_bucket": storage_bucket,
        },
        "client": [
            {
                "client_info": {
                    "mobilesdk_app_id": f"1:{project_number}:android:5f746335c0f3b1e577be8e",
                    "android_client_info": {"package_name": target_pkg},
                },
                "oauth_client": [
                    {
                        "client_id": "634436296331-d3fd9bnd12fdgc3kd32246iki9vr33nk.apps.googleusercontent.com",
                        "client_type": 1,
                        "android_info": {
                            "package_name": target_pkg,
                            "certificate_hash": "14e5a1119d400107c447012e58a251c1df879df5",
                        },
                    },
                    {
                        "client_id": "634436296331-hu5a4n63i6lgrqtn04pufh91b58jum9l.apps.googleusercontent.com",
                        "client_type": 1,
                        "android_info": {
                            "package_name": target_pkg,
                            "certificate_hash": "d53eb5bfd3cabf4819b27f33f073651bcc249526",
                        },
                    },
                    {
                        "client_id": "634436296331-2rj0kujdmlo1ch13165jb9hbqqpogl1v.apps.googleusercontent.com",
                        "client_type": 3,
                    },
                ],
                "api_key": [{"current_key": api_key}],
                "services": {
                    "appinvite_service": {
                        "other_platform_oauth_client": [
                            {
                                "client_id": "634436296331-2rj0kujdmlo1ch13165jb9hbqqpogl1v.apps.googleusercontent.com",
                                "client_type": 3,
                            }
                        ]
                    }
                },
            }
        ],
        "configuration_version": "1",
    }
    os.makedirs(os.path.dirname(gs_path), exist_ok=True)
    with open(gs_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, indent=2)
    print("Prepared app/google-services.json for APK build.")
PY
fi

chmod +x ./gradlew 2>/dev/null || true

echo "Building Debug APK... Please wait (first run downloads Gradle/dependencies)."
sh ./gradlew assembleDebug --stacktrace

APK_SRC="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$APK_SRC" ]; then
  echo "[ERROR] Build finished, but $APK_SRC was not found."
  exit 1
fi

mkdir -p apk
cp "$APK_SRC" "apk/Rafiqul-Islam.apk"

echo ""
echo "=========================================="
echo "  SUCCESS! APK is ready:"
echo "  1) $SCRIPT_DIR/apk/Rafiqul-Islam.apk"
echo "  2) $SCRIPT_DIR/$APK_SRC"
echo "=========================================="
