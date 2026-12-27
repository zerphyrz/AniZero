#!/bin/bash
# Builds build/AniZero-<version>-macos.dmg. Runs on a Mac with Apple silicon, Xcode's command line
# tools and JDK 21.
set -euo pipefail
cd "$(dirname "$0")"

tools=app/tools/macos-arm64
app=app/build/compose/binaries/main/app/AniZero.app
mkdir -p $tools build/downloads

fetch() { # url sha256 file
    [ -f "$3" ] || curl -fsSL --retry 3 -o "$3" "$1"
    echo "$2  $3" | shasum -a 256 -c - >/dev/null || { echo "Wrong file: $1"; rm "$3"; exit 1; }
}

. ./find-libraries.sh

step_tools() {
    # The video player: libmpv, from the media-kit project
    fetch https://github.com/media-kit/libmpv-darwin-build/releases/download/v0.7.2/libmpv-libs_v0.7.2_macos-arm64-video-full.tar.gz \
        9dfda56bd9ec860b8f66c9b73bba16a61cec9bcf3ffc5ad9630e180123bf0a4f build/downloads/libmpv.tar.gz
    tar -xzf build/downloads/libmpv.tar.gz -C $tools --strip-components 1
    # For thumbnails, joining episodes and downloads
    fetch https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/ffmpeg-darwin-arm64.gz \
        8923876afa8db5585022d7860ec7e589af192f441c56793971276d450ed3bbfa build/downloads/ffmpeg.gz
    fetch https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/ffprobe-darwin-arm64.gz \
        d986a8ec7b030899fe66a8a288ed809a3543338705a3ce178cfb85869c5d80be build/downloads/ffprobe.gz
    gunzip -c build/downloads/ffmpeg.gz > $tools/ffmpeg
    gunzip -c build/downloads/ffprobe.gz > $tools/ffprobe
    find_libraries install_name_tool objdump $tools
    # Web pages and Touch ID
    swiftc -O -swift-version 5 -target arm64-apple-macos14.0 helper/main.swift -o $tools/anizero-helper \
        -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __info_plist -Xlinker helper/Info.plist
    strip -x $tools/anizero-helper
    chmod -R u+w $tools
    chmod +x $tools/ffmpeg $tools/ffprobe $tools/anizero-helper
}

step_app() {
    ./gradlew :app:createDistributable --stacktrace
    # The debug information is only for developers
    find "$app" -name '*.dylib' -exec strip -x {} \; 2>/dev/null || true
    check
    sign
}

# Everything in the app has to run on macOS 14
check() {
    local file minimum
    find "$app/Contents" -type f \( -name '*.dylib' -o -name '*.jnilib' -o -perm +111 \) | while read -r file; do
        minimum=$(vtool -show-build "$file" 2>/dev/null | awk '/minos|^ *version/ {print $2; exit}')
        echo "${minimum:-?} ${file#"$app/"}"
    done | sort -rn | tee build/minimum.txt | head -5
    if awk '$1 != "?" && $1 + 0 > 14 {found = 1} END {exit !found}' build/minimum.txt; then
        echo "Not for macOS 14"
        exit 1
    fi
}

sign() {
    # Without an Apple developer account: only valid as "nobody changed it", but macOS needs it
    find "$app/Contents" -type f \( -name '*.dylib' -o -perm +111 \) ! -path '*/Contents/MacOS/*' \
        -exec codesign --force --sign - --timestamp=none {} \; 2>/dev/null
    codesign --force --deep --sign - --timestamp=none "$app"
    codesign --verify --deep --strict "$app"
}

# Classes that are used when it starts are prepared, so that it starts faster and with less work.
# classes.txt is written by a start of the app with -XX:DumpLoadedClassList
step_archive() {
    local list=$PWD/build/classes.txt
    [ -s "$list" ] || { echo "No list of classes"; return; }
    rm -f "$app/Contents/app/anizero.jsa"
    JAVA_TOOL_OPTIONS="-Xshare:dump -XX:SharedClassListFile=$list" "$app/Contents/MacOS/AniZero" \
        > build/archive.txt 2>&1 || true
    ls -la "$app/Contents/app/anizero.jsa"
    sign
}

step_dmg() {
    local version folder
    version=$(defaults read "$PWD/$app/Contents/Info" CFBundleShortVersionString)
    folder=$(mktemp -d)
    ditto "$app" "$folder/AniZero.app"
    ln -s /Applications "$folder/Applications"
    rm -f build/AniZero-*.dmg
    hdiutil create -quiet -volname AniZero -srcfolder "$folder" -fs APFS -format ULMO "build/AniZero-$version-macos.dmg"
    rm -r "$folder"
    ls -la build/*.dmg
}

for step in "${@:-tools app dmg}"; do for name in $step; do "step_$name"; done; done
