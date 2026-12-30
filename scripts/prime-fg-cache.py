#!/usr/bin/env python3
"""Prime ForgeGradle 1.2.3 cache with Minecraft 1.7.10 artifacts from current mirrors.

ForgeGradle 1.2.3 hardcodes 2014 S3 URLs that no longer exist
(http://s3.amazonaws.com/Minecraft.Download/...). Its DownloadTask and
EtagDownloadTask keep cached files when valid sidecar hashes/etags exist,
so seeding the cache lets the standard Gradle release build run unchanged.
"""

import hashlib
import json
import os
import sys
import urllib.request
import zipfile

MC_VERSION = "1.7.10"
OLD_BASE = "http://s3.amazonaws.com/Minecraft.Download/versions/" + MC_VERSION
MANIFEST = "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json"
MCP_VERSIONS = "https://maven.minecraftforge.net/releases/de/oceanlabs/mcp/versions.json"


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Haswell-Forge-CI/1.0"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        return resp.read()


def md5(data):
    return hashlib.md5(data).hexdigest()


def fg_hash(path):
    """Reproduce Constants.hash(File) from ForgeGradle 1.2.3."""
    if path.endswith((".zip", ".jar")):
        h = hashlib.md5()
        with zipfile.ZipFile(path) as zf:
            for name in zf.namelist():
                h.update(name.encode("utf-8"))
                h.update(zf.read(name))
        return h.hexdigest()
    with open(path, "rb") as fh:
        return md5(fh.read())


def write_file(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as fh:
        fh.write(data)
    print("Primed", path, len(data), "bytes")


def prime_cached_download(cache_dir, rel_path, url, old_url):
    """Write cached output + <name>.md5 sidecar expected by CachedTask."""
    dest = os.path.join(cache_dir, rel_path)
    write_file(dest, fetch(url))
    sidecar = "\n".join([fg_hash(dest), md5(old_url.encode("utf-8"))])
    with open(dest + ".md5", "w", encoding="ascii") as fh:
        fh.write(sidecar)
    print("  sidecar:", sidecar.replace("\n", " | "))


def main():
    gradle_home = os.environ.get("GRADLE_USER_HOME")
    if not gradle_home:
        print("GRADLE_USER_HOME is not set", file=sys.stderr)
        return 1
    cache_dir = os.path.join(gradle_home, "caches", "minecraft")

    manifest = json.loads(fetch(MANIFEST).decode("utf-8"))
    version_entry = next(v for v in manifest["versions"] if v["id"] == MC_VERSION)
    version = json.loads(fetch(version_entry["url"]).decode("utf-8"))
    asset_index = version["assetIndex"]["id"]

    # EtagDownloadTask leaves existing files intact when the old URL 404s.
    version_json = json.dumps(version, indent=2).replace("\r\n", "\n") + "\n"
    write_file(os.path.join(cache_dir, "versionJsons", MC_VERSION + ".json"),
               version_json.encode("utf-8"))
    write_file(os.path.join(cache_dir, "assets", "indexes", asset_index + ".json"),
               fetch(version["assetIndex"]["url"]))
    write_file(os.path.join(cache_dir, "McpMappings.json"), fetch(MCP_VERSIONS))

    prime_cached_download(
        cache_dir,
        os.path.join("net", "minecraft", "minecraft", MC_VERSION,
                     "minecraft-" + MC_VERSION + ".jar"),
        version["downloads"]["client"]["url"],
        OLD_BASE + "/" + MC_VERSION + ".jar",
    )
    prime_cached_download(
        cache_dir,
        os.path.join("net", "minecraft", "minecraft_server", MC_VERSION,
                     "minecraft_server-" + MC_VERSION + ".jar"),
        version["downloads"]["server"]["url"],
        OLD_BASE + "/minecraft_server." + MC_VERSION + ".jar",
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
