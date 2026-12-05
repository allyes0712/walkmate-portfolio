#!/usr/bin/env bash
# Regenerate the catalog's 512px PNGs from actual Filament GLB renders.
# Usage: JAVA_HOME=<Android Studio JBR> bash tools/garden_shop/capture_previews.sh [emulator-5554]
set -euo pipefail
project_root="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$project_root"
capture_serial="${1:-emulator-5554}"
case "$capture_serial" in emulator-*) ;; *) echo 'Use an emulator for catalog capture.' >&2; exit 1 ;; esac
capture_adb="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}/platform-tools/adb"
capture_tmp="$(mktemp -d)"
trap 'rm -rf "$capture_tmp"' EXIT
cat > "$capture_tmp/tests.gradle" <<'GRADLE'
gradle.projectsEvaluated {
    def app = gradle.rootProject.project(':app')
    app.tasks.named('compileDebugAndroidTestKotlin').configure {
        setSource(app.fileTree('src/androidTest/java/com/example/chatagent/feature/game/shop') { include '**/*.kt' })
    }
}
GRADLE
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -PisolatedRefactorTests=true --init-script "$capture_tmp/tests.gradle" --offline
"$capture_adb" -s "$capture_serial" install -r app/build/outputs/apk/debug/app-debug.apk
"$capture_adb" -s "$capture_serial" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
"$capture_adb" -s "$capture_serial" shell am instrument -w -r \
    -e class com.example.chatagent.feature.game.shop.GardenShopPreviewCaptureTest -e captureShopPreviews true \
    com.walkmate.refactor.test/androidx.test.runner.AndroidJUnitRunner | tee "$capture_tmp/result.log"
grep -q 'OK (1 test)' "$capture_tmp/result.log"
"$capture_adb" -s "$capture_serial" exec-out run-as com.walkmate.refactor tar -cf - -C files/shop-previews . > "$capture_tmp/previews.tar"
mkdir -p app/src/main/assets/models/items/previews
tar -xf "$capture_tmp/previews.tar" -C app/src/main/assets/models/items/previews
# Package the generated images in the regular app, restoring the normal debug APK.
./gradlew :app:assembleDebug --offline
