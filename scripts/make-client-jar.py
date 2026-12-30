#!/usr/bin/env python3
"""Build a ready-to-use Haswell-Forge client jar for Minecraft 1.7.10.

Merges the clean (unpatched) Mojang 1.7.10 client jar with the contents
of the Haswell-Forge universal jar - the classic manual-install layout.

The Minecraft classes stay clean on purpose: at runtime FML applies
``binpatches.pack.lzma`` from the universal contents in memory and aborts
on checksum mismatch, so pre-patched classes must not be baked in.

Signature files (META-INF/*.SF, *.RSA, ...) and old manifests are dropped
and replaced with a fresh manifest pointing at LaunchWrapper/FMLTweaker.

The resulting jar replaces the version jar inside an existing Forge
1.7.10 profile folder (``versions/<profile>/<profile>.jar``).

Usage: make-client-jar.py <minecraft-client.jar> <forge-universal.jar> <output.jar>
"""

import sys
import zipfile

REQUIRED_ENTRIES = [
    "binpatches.pack.lzma",
    "cpw/mods/fml/common/launcher/FMLTweaker.class",
    "net/minecraft/client/main/Main.class",
]

MANIFEST = (
    "Manifest-Version: 1.0\r\n"
    "Main-Class: net.minecraft.launchwrapper.Launch\r\n"
    "TweakClass: cpw.mods.fml.common.launcher.FMLTweaker\r\n"
    "Haswell-Forge-Client: 1.7.10 (internal version 14.0.0.0)\r\n"
    "\r\n"
)


def is_signature_or_manifest(name):
    upper = name.upper()
    if upper == "META-INF/MANIFEST.MF":
        return True
    if upper.startswith("META-INF/"):
        leaf = upper.rsplit("/", 1)[-1]
        return leaf.endswith((".SF", ".RSA", ".DSA", ".EC")) or leaf.startswith("SIG-")
    return False


def read_entries(path, into):
    with zipfile.ZipFile(path) as zf:
        for name in zf.namelist():
            if name.endswith("/"):
                continue
            if is_signature_or_manifest(name):
                continue
            into[name] = zf.read(name)


def main(argv):
    if len(argv) != 4:
        print(__doc__.strip().splitlines()[-1], file=sys.stderr)
        return 2
    client_jar, universal_jar, output_jar = argv[1:4]

    entries = {}
    read_entries(client_jar, entries)
    read_entries(universal_jar, entries)  # universal wins on duplicates

    for required in REQUIRED_ENTRIES:
        if required not in entries:
            print(f"error: required entry {required} missing from merged jar", file=sys.stderr)
            return 1
    if not any(name.startswith("deobfuscation_data-") and name.endswith(".lzma") for name in entries):
        print("error: deobfuscation data missing from merged jar", file=sys.stderr)
        return 1

    with zipfile.ZipFile(output_jar, "w", zipfile.ZIP_DEFLATED) as out:
        out.writestr("META-INF/MANIFEST.MF", MANIFEST)
        for name in sorted(entries):
            out.writestr(name, entries[name])

    print(f"Wrote {output_jar}: {len(entries) + 1} entries")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
