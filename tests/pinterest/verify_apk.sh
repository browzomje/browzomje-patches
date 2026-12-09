#!/usr/bin/env bash
set -euo pipefail

firebase=()
microg=()
quick=()
messages=()
create=()
while [[ "${1:-}" == --* ]]; do
    case "$1" in
        --firebase-registration) firebase=(--firebase-registration) ;;
        --microg) microg=(--microg) ;;
        --quick-save) quick=(--quick-save) ;;
        --bottom-bar-messages) messages=(--bottom-bar-messages) ;;
        --bottom-bar-create) create=(--bottom-bar-create) ;;
        *) break ;;
    esac
    shift
done
if [[ $# != 6 ]]; then
    echo 'Usage: bash tests/pinterest/verify_apk.sh [--firebase-registration] [--microg] [--quick-save] [--bottom-bar-messages] [--bottom-bar-create] VERSION ORIGINAL.apk PATCHED.apk PATCH.log MORPHE_CLI.jar APKSIGNER' >&2
    exit 2
fi

version=$1
original=$2
patched=$3
log=$4
cli=$5
apksigner=$6
checks=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)

case "$version" in
    14.39.0|14.43.0|14.44.0|14.45.0|14.46.0|14.47.0) ;;
    *) printf 'No complete DEX check inventory for Pinterest %s\n' "$version" >&2; exit 2 ;;
esac

for file in "$original" "$patched" "$log" "$cli"; do
    [[ -f "$file" ]] || { printf 'Required input missing: %s\n' "$file" >&2; exit 2; }
done

python3 "$checks/check_patch_log.py" --version "$version" "${firebase[@]}" "${microg[@]}" "${quick[@]}" "${messages[@]}" "${create[@]}" "$log"
"$apksigner" verify "$patched"
printf 'PASS APK signature\n'

for check in CheckHomeRefreshDex CheckSaveTooltipDex CheckScreenshotDex CheckStartupTabDex CheckVideoFeedDex; do
    java -cp "$cli" "$checks/$check.java" "$original" "$patched" "$version"
done
dex_classes=$(mktemp -d)
trap 'rm -rf -- "$dex_classes"' EXIT
javac -cp "$cli" -d "$dex_classes" "$checks/CheckRegressionDex.java" "$checks/CheckDownloadFeedbackDex.java" "$checks/CheckBoardPagingDex.java" "$checks/CheckImageDownloadButtonDex.java" "$checks/CheckSettingsEntryDex.java"
java -cp "$cli:$dex_classes" CheckDownloadFeedbackDex "$original" "$patched"
if [[ "$version" == 14.44.0 || "$version" == 14.45.0 || "$version" == 14.46.0 || "$version" == 14.47.0 ]]; then
    java -cp "$cli:$dex_classes" CheckBoardPagingDex "$original" "$patched"
    java -cp "$cli:$dex_classes" CheckImageDownloadButtonDex "$original" "$patched"
    java -cp "$cli:$dex_classes" CheckSettingsEntryDex "$original" "$patched" "$version"
fi
if [[ ${#quick[@]} != 0 ]]; then
    java -cp "$cli" "$checks/CheckRegressionDex.java" "$original" "$patched" "$version"
fi
if [[ "$version" == 14.45.0 || "$version" == 14.46.0 || "$version" == 14.47.0 ]]; then
    java -cp "$cli" "$checks/CheckMenusDex.java" "$original" "$patched" "$version"
fi
if [[ ${#firebase[@]} != 0 ]]; then
    java -cp "$cli" "$checks/CheckFirebaseRegistrationDex.java" "$original" "$patched" "$version"
fi

if [[ ${#microg[@]} != 0 ]]; then
    java -cp "$cli" "$checks/CheckMicroGRouteDex.java" "$original" "$patched"
fi

if [[ ${#messages[@]} != 0 && ${#create[@]} != 0 ]]; then
    javac -cp "$cli:$dex_classes" -d "$dex_classes" "$checks/CheckBottomBarDex.java"
    java -cp "$cli:$dex_classes" CheckBottomBarDex "$original" "$patched" "$version"
fi

printf 'PASS Pinterest %s static checks. Android behavior requires a separate device run.\n' "$version"
printf 'Original, patched APK, and patch log SHA-256 in that order\n'
for file in "$original" "$patched" "$log"; do
    sha256sum -- "$file" | cut -d ' ' -f 1
done
