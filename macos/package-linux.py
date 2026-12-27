"""Writes what jpackage writes on a Mac: Info.plist and the settings of the launcher.
Also checks that every program and library is for Apple silicon and runs on macOS 14."""
import plistlib
import re
import struct
import sys
import zipfile
from pathlib import Path

contents, version, gradle, extra = Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3]).read_text(), sys.argv[4]
work = contents.parent.parent
app = contents / "app"


def minimum(data):
    """The oldest macOS it runs on, None if it isn't a program or library for a Mac."""
    if data[:4] in (b"\xca\xfe\xba\xbe", b"\xca\xfe\xba\xbf") and len(data) > 8 and data[7] < 20:
        for i in range(data[7]):
            kind, _, offset, size, _ = struct.unpack(">5I", data[8 + i * 20:28 + i * 20])
            if kind == 0x0100000C:
                return minimum(data[offset:offset + size])
        raise SystemExit("not for Apple silicon")
    if data[:4] != b"\xcf\xfa\xed\xfe":
        return None
    if data[4:8] != b"\x0c\x00\x00\x01":
        raise SystemExit("not for Apple silicon")
    position, found = 32, None
    for _ in range(struct.unpack("<I", data[16:20])[0]):
        command, size = struct.unpack("<II", data[position:position + 8])
        if command == 0x32:
            found = struct.unpack("<I", data[position + 12:position + 16])[0]
        if command == 0x24:
            found = struct.unpack("<I", data[position + 8:position + 12])[0]
        position += size
    return (found >> 16) + (found >> 8 & 0xFF) / 100 if found else 0


def unsign(path):
    """Without the signature of whoever made it, whose rules would still be there in the new one."""
    data = bytearray(path.read_bytes())
    if data[:4] != b"\xcf\xfa\xed\xfe":
        raise SystemExit(f"{path} has more than one version")
    count, total = struct.unpack("<II", data[16:24])
    position, linkedit, commands = 32, None, []
    for _ in range(count):
        command, size = struct.unpack("<II", data[position:position + 8])
        if command == 0x19 and data[position + 8:position + 18] == b"__LINKEDIT":
            linkedit = position
        commands.append((command, position, size))
        position += size
    signature = next((it for it in commands if it[0] == 0x1D), None)
    if signature is None:
        return
    _, position, size = signature
    if linkedit > position:
        raise SystemExit(f"{path} can't be signed again")
    start, length = struct.unpack("<II", data[position + 8:position + 16])
    if start + length != len(data):
        raise SystemExit(f"{path} has something after its signature")
    offset, = struct.unpack("<Q", data[linkedit + 40:linkedit + 48])
    data[linkedit + 48:linkedit + 56] = struct.pack("<Q", start - offset)
    end = 32 + total
    data[position:end] = data[position + size:end] + bytes(size)
    data[16:24] = struct.pack("<II", count - 1, total - size)
    path.write_bytes(data[:start])


def check(name, data):
    try:
        needed = minimum(data)
    except SystemExit as e:
        raise SystemExit(f"{name}: {e}") from None
    if needed is not None and needed > 14:
        raise SystemExit(f"{name} needs macOS {needed}")
    return needed


# The library that draws everything is next to the jars, and not in one
for jar in app.glob("*skiko-awt-runtime*.jar"):
    with zipfile.ZipFile(jar) as archive:
        entries = {i: archive.read(i) for i in archive.infolist()}
    if not any(i.filename.endswith(".dylib") for i in entries):
        jar.unlink()
        continue
    with zipfile.ZipFile(jar, "w", zipfile.ZIP_DEFLATED) as archive:
        for info, data in entries.items():
            if info.filename.endswith(".dylib"):
                (app / info.filename).write_bytes(data)
            else:
                archive.writestr(info, data)

needed = {}
for path in contents.rglob("*"):
    if path.is_file():
        if path.suffix == ".jar":
            with zipfile.ZipFile(path) as archive:
                for name in archive.namelist():
                    if not name.endswith(".class"):
                        needed[f"{path.name}!{name}"] = check(name, archive.read(name))
        else:
            needed[str(path)] = check(path, path.read_bytes())
needed = {name: value for name, value in needed.items() if value is not None}
for name, value in sorted(needed.items(), key=lambda it: -it[1])[:6]:
    print(f"macOS {value:g}: {name.removeprefix(str(contents))}")
for name in needed:
    if "!" not in name:
        unsign(Path(name))
launcher = str(contents / "MacOS/AniZero")
(work / "binaries.txt").write_text("".join(f"{n}\n" for n in sorted(needed) if "!" not in n and n != launcher))

arguments = re.search(r"jvmArgs\((.*?)\n        \)", gradle, re.S).group(1)
options = [it.replace("\\$", "$") for it in re.findall(r'^\s*"(.+)",$', arguments, re.M)]
# app.jar first, like Gradle does it
jars = sorted((it.name for it in app.glob("*.jar")), key=lambda it: (it != "app.jar", it))
lines = ["[Application]", *(f"app.classpath=$APPDIR/{it}" for it in jars), "app.mainclass=app.anizero.mac.MainKt", ""]
lines += ["[JavaOptions]"] + [
    f"java-options={it}" for it in [
        f"-Djpackage.app-version={version}",
        "-Dcompose.application.resources.dir=$APPDIR/resources",
        "-Dcompose.application.configure.swing.globals=true",
        *options,
        "-Dskiko.library.path=$APPDIR",
    ]
]
(app / "AniZero.cfg").write_text("\n".join(lines) + "\n")

common = {
    "CFBundleDevelopmentRegion": "English",
    "CFBundleInfoDictionaryVersion": "6.0",
    "CFBundleShortVersionString": version,
    "CFBundleSignature": "????",
    "CFBundleVersion": version,
}
info = plistlib.loads(f"<plist version='1.0'><dict>{Path(extra).read_text()}</dict></plist>".encode())
info |= common | {
    "LSMinimumSystemVersion": "14.0",
    "CFBundleAllowMixedLocalizations": True,
    "CFBundleExecutable": "AniZero",
    "CFBundleIconFile": "AniZero.icns",
    "CFBundleIdentifier": "app.anizero",
    "CFBundleName": "AniZero",
    "CFBundlePackageType": "APPL",
    "LSApplicationCategoryType": "public.app-category.entertainment",
    "NSHumanReadableCopyright": "Apache License 2.0",
}
(contents / "Info.plist").write_bytes(plistlib.dumps(info))
(contents / "runtime/Contents/Info.plist").write_bytes(plistlib.dumps(common | {
    "CFBundleExecutable": "libjli.dylib",
    "CFBundleIdentifier": "com.oracle.java.app.anizero",
    "CFBundleName": "Java Runtime Image",
    "CFBundlePackageType": "BNDL",
}))
