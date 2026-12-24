#!/usr/bin/env bash
set -euo pipefail

# -----------------------------------------------------------------------------
# AntiGem APK Build & Output Packager
# --app-id <10-byte package> and --app-name <label> override this variant's defaults.
# --x86_64 builds the x86_64 APK instead of the arm64 one (gradle -Pabi=x86_64);
# --chroot builds the arm64 APK with the Ubuntu chroot's Linux bridge (gradle -Pchroot=true). The normal arm64 release
# leaves that bridge out; the x86_64 APK always has it. Debug builds have it unless gradle -Pchroot=false.
# -----------------------------------------------------------------------------

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
OUTPUT_DIR="${ROOT_DIR}/output"

MODE="debug"
ABI="arm64"
CHROOT=""
GRADLE_ARGS=()
while (( $# )); do
    case "$1" in
        --release|-r) MODE="release" ;;
        --x86_64) ABI="x86_64" ;;
        --chroot) CHROOT="true" ;;
        --app-id|--app-name|--app-id=*|--app-name=*)
            option="${1%%=*}"
            if [[ "$1" == *=* ]]; then
                value="${1#*=}"
            elif (( $# >= 2 )) && [[ "$2" != -* ]]; then
                value="$2"
                shift
            else
                echo "Missing value for $option" >&2
                exit 2
            fi
            if [[ -z "$value" ]]; then
                echo "Empty value for $option" >&2
                exit 2
            fi
            if [[ "$option" == --app-id ]]; then
                GRADLE_ARGS+=("-PappId=$value")
            else
                GRADLE_ARGS+=("-PappName=$value")
            fi
            ;;
        *) echo "Unknown build option: $1" >&2; exit 2 ;;
    esac
    shift
done
# file names: the arm64 build has none of these suffixes (the in-app updater asks for the name of its own build)
SUFFIX=""
ARCHIVE="antiGem"
BRIDGE_ARCH="arm64"
GRADLE_ARGS+=(-Pabi="${ABI}")
if [[ "${ABI}" == "x86_64" ]]; then
    SUFFIX="-x86_64"
    ARCHIVE="antiGem-x86_64"
    BRIDGE_ARCH="amd64"
elif [[ "${CHROOT}" == "true" ]]; then
    SUFFIX="-chroot"
    ARCHIVE="antiGem-chroot"
    GRADLE_ARGS+=(-Pchroot=true)
fi

echo "================================================================="
echo "🚀 Building AntiGem Packages in [${MODE^^}] mode for ${ABI}${SUFFIX:+ (${SUFFIX#-})}"
echo "================================================================="

# The highest version_code in version.json determines the APK name for every channel.
VERSION_NAME=$(python3 "${SCRIPT_DIR}/release_version.py" name "${ROOT_DIR}/version.json")
VERSION_CODE=$(python3 "${SCRIPT_DIR}/release_version.py" code "${ROOT_DIR}/version.json")
CHANNEL=$(python3 "${SCRIPT_DIR}/release_version.py" channel "${ROOT_DIR}/version.json")

echo "📦 Version Name: v${VERSION_NAME} (Code: ${VERSION_CODE}, ${CHANNEL})"
mkdir -p "${OUTPUT_DIR}"

APKS_SRC="${ROOT_DIR}/app/build/outputs/apk"
if [[ "${MODE}" == "release" ]]; then
    echo "🔨 Compiling Release (:app:assembleRelease)..."
    "${ROOT_DIR}/gradlew" -p "${ROOT_DIR}" :app:assembleRelease "${GRADLE_ARGS[@]}"
    # the release asset; the in-app updater downloads releases/download/v<version>/AntiGem-v<version><suffix>.apk
    cp "${APKS_SRC}/release/${ARCHIVE}-release.apk" "${OUTPUT_DIR}/AntiGem-v${VERSION_NAME}${SUFFIX}.apk"
else
    echo "🔨 Compiling Debug (:app:assembleDebug)..."
    "${ROOT_DIR}/gradlew" -p "${ROOT_DIR}" :app:assembleDebug "${GRADLE_ARGS[@]}"
    cp "${APKS_SRC}/debug/${ARCHIVE}-debug.apk" "${OUTPUT_DIR}/AntiGem-v${VERSION_NAME}${SUFFIX}-debug.apk"

    # the APK ships the bridge xz-compressed; the uncompressed build is kept under app/build
    if [[ -f "${ROOT_DIR}/app/build/intermediates/agyIdeBridge/agy_ide_bridge" ]]; then
        cp "${ROOT_DIR}/app/build/intermediates/agyIdeBridge/agy_ide_bridge" "${OUTPUT_DIR}/agy_ide_bridge-v${VERSION_NAME}-android-${BRIDGE_ARCH}"
    fi
fi

echo ""
echo "================================================================="
echo "✅ Build Complete! Generated Artifacts in: ${OUTPUT_DIR}"
echo "================================================================="
ls -lh "${OUTPUT_DIR}"/* 2>/dev/null || true
echo "================================================================="
