#!/bin/bash
# Builds build/AniZero-<version>-macos.dmg on Linux, for when there's no Mac. It's the same app as the
# one of package.sh, except that web pages and Touch ID need the helper, which only a Mac can compile:
# it's part of the app when app/tools/macos-arm64/anizero-helper is there. It can't be started here.
# Needs JDK 21, cmake, a C compiler, hfsprogs, python3 and llvm.
set -euo pipefail
cd "$(dirname "$0")"

tools=app/tools/macos-arm64
work=$PWD/build/linux
app=$work/AniZero.app
downloads=$PWD/build/downloads
mkdir -p $tools "$work" "$downloads"

fetch() { # url sha256 file
    [ -f "$downloads/$3" ] || curl -fsSL --retry 3 -o "$downloads/$3" "$1"
    echo "$2  $downloads/$3" | sha256sum -c - >/dev/null || { echo "Wrong file: $1"; rm "$downloads/$3"; exit 1; }
}

unpack() { # file folder
    rm -rf "${work:?}/$2"
    mkdir -p "$work/$2"
    tar -xzf "$downloads/$1" -C "$work/$2" --strip-components 1
}

. ./find-libraries.sh

jdk=https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.12%2B8
fetch $jdk/OpenJDK21U-jdk_aarch64_mac_hotspot_21.0.12_8.tar.gz 021d629349ebc12a409faa517b837ec80ceee8f58a5ac85c788ecad07ca6881c jdk-mac.tar.gz
fetch $jdk/OpenJDK21U-jdk_x64_linux_hotspot_21.0.12_8.tar.gz e4446ff06a276155697597cc0f1b15da004ff083f4964a35271ecee567177370 jdk-linux.tar.gz
fetch https://github.com/indygreg/apple-platform-rs/releases/download/apple-codesign%2F0.29.0/apple-codesign-0.29.0-x86_64-unknown-linux-musl.tar.gz \
    dbe85cedd8ee4217b64e9a0e4c2aef92ab8bcaaa41f20bde99781ff02e600002 rcodesign.tar.gz
# The video player: libmpv, from the media-kit project
fetch https://github.com/media-kit/libmpv-darwin-build/releases/download/v0.7.2/libmpv-libs_v0.7.2_macos-arm64-video-full.tar.gz \
    9dfda56bd9ec860b8f66c9b73bba16a61cec9bcf3ffc5ad9630e180123bf0a4f libmpv.tar.gz
tar -xzf "$downloads/libmpv.tar.gz" -C $tools --strip-components 1
# For thumbnails, joining episodes and downloads
fetch https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/ffmpeg-darwin-arm64.gz \
    8923876afa8db5585022d7860ec7e589af192f441c56793971276d450ed3bbfa ffmpeg.gz
fetch https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/ffprobe-darwin-arm64.gz \
    d986a8ec7b030899fe66a8a288ed809a3543338705a3ce178cfb85869c5d80be ffprobe.gz
gunzip -c "$downloads/ffmpeg.gz" > $tools/ffmpeg
gunzip -c "$downloads/ffprobe.gz" > $tools/ffprobe
# Makes the .dmg
commit=7ac55ec64c96f7800d9818ce64c79670e7f02b67
[ -f "$downloads/libdmg.tar.gz" ] ||
    curl -fsSL -o "$downloads/libdmg.tar.gz" https://codeload.github.com/fanquake/libdmg-hfsplus/tar.gz/$commit
[ "$(gunzip -c "$downloads/libdmg.tar.gz" | git get-tar-commit-id)" = $commit ]

[ -x "$work/jdk-linux/bin/jlink" ] || unpack jdk-linux.tar.gz jdk-linux
[ -d "$work/jdk-mac/Contents" ] || unpack jdk-mac.tar.gz jdk-mac
[ -x "$work/rcodesign/rcodesign" ] || unpack rcodesign.tar.gz rcodesign
if [ ! -x "$work/libdmg/build/dmg/dmg" ]; then
    unpack libdmg.tar.gz libdmg
    # Only for encrypted ones
    sed -i 's/add_definitions(-DHAVE_CRYPT)//' "$work/libdmg/dmg/CMakeLists.txt"
    cmake -S "$work/libdmg" -B "$work/libdmg/build" -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 > "$work/libdmg.txt" 2>&1
    make -C "$work/libdmg/build" dmg-bin hfsplus >> "$work/libdmg.txt" 2>&1
fi

[ "${SKIP_GRADLE:-}" ] || ./gradlew :app:smallJars :app:torrentTool -PforMac --console=plain -q
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' ../app/build.gradle.kts)

rm -rf "$app"
contents=$app/Contents
mkdir -p "$contents"/{MacOS,Resources,app/resources,runtime/Contents/MacOS}

# Java, with the parts app/build.gradle.kts asks for
modules=$(tr -d '\n ' < app/build.gradle.kts | sed 's/.*modules(\([^)]*\)).*/\1/; s/"//g; s/\/\/[^,]*towritetext//; s/,$//')
"$work/jdk-linux/bin/jlink" --module-path "$work/jdk-mac/Contents/Home/jmods" \
    --add-modules "java.base,java.desktop,$modules" \
    --strip-java-debug-attributes --no-header-files --no-man-pages --strip-native-commands \
    --output "$contents/runtime/Contents/Home" 2>/dev/null
cp "$contents/runtime/Contents/Home/lib/libjli.dylib" "$contents/runtime/Contents/MacOS/"
rm -rf "$work/jpackage"
"$work/jdk-linux/bin/jmod" extract --dir "$work/jpackage" "$work/jdk-mac/Contents/Home/jmods/jdk.jpackage.jmod" 2>/dev/null
launcher=$work/jpackage/classes/jdk/jpackage/internal/resources/jpackageapplauncher
install -m 755 "$launcher" "$contents/MacOS/AniZero"

cp app/build/small-jars/*.jar "$contents/app/"
cp $tools/* "$contents/app/resources/"
chmod 755 "$contents"/app/resources/{ffmpeg,ffprobe}
install_name_tool=$(command -v llvm-install-name-tool || ls /usr/bin/llvm-install-name-tool-* | tail -1)
find_libraries "$install_name_tool" llvm-objdump "$contents"/app/resources
cp icon/AniZero.icns "$contents/Resources/"
printf 'APPL????' > "$contents/PkgInfo"
python3 -I package-linux.py "$contents" "$version" app/build.gradle.kts app/Info.plist.xml

# Without an Apple developer account: only valid as "nobody changed it", but macOS needs it
sign() { "$work/rcodesign/rcodesign" sign "$@" >> "$work/sign.txt" 2>&1 || { tail "$work/sign.txt"; exit 1; }; }
rm -f "$work/sign.txt"
while read -r file; do sign --binary-identifier "$(basename "$file" .dylib)" "$file"; done < "$work/binaries.txt"
sign "$contents/runtime"
sign "$app"

# A disk image with the app and a link to the folder it belongs in
image=$work/image.hfs
size=$(($(du -sm "$app" | cut -f1) + 40))
rm -f "$image"
truncate -s ${size}M "$image"
mkfs.hfsplus -v AniZero "$image" > /dev/null
hfs() { "$work/libdmg/build/hfs/hfsplus" "$image" "$@" > "$work/hfs.txt"; }
rm -rf "$work/root"
mkdir "$work/root"
cp -r "$app" "$work/root/"
hfs addall "$work/root" /
hfs symlink /Applications /Applications
find "$app" -type d -o -type f -perm -100 | sed "s|^$work||" | while read -r path; do hfs chmod 755 "$path"; done
rm -f build/AniZero-*.dmg
"$work/libdmg/build/dmg/dmg" dmg "$image" "build/AniZero-$version-macos.dmg" > "$work/dmg.txt"
ls -la build/AniZero-*.dmg
