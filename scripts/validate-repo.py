#!/usr/bin/env python3
"""Structural and security regression checks for Haswell-Forge.

Runs without a JDK so it can guard the repository even when a full ForgeGradle
build is not available. Usage: python3 scripts/validate-repo.py
"""

import glob
import json
import os
import re
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
errors = []


def fail(path, message):
    errors.append("{}: {}".format(path, message))


def rel(path):
    return os.path.relpath(path, ROOT)


def check_json_and_dependencies():
    log4j_re = re.compile(r"org\.apache\.logging\.log4j:(log4j-(?:api|core)):([0-9][^\s\"']*)")
    min_java6_safe = (2, 3, 1)  # 2.3.1 fixes CVE-2021-44228/45046/45105/44832 on Java 6

    for path in sorted(glob.glob(os.path.join(ROOT, "fml", "jsons", "*.json"))):
        try:
            with open(path, encoding="utf-8") as fh:
                data = json.load(fh)
        except (ValueError, OSError) as exc:
            fail(rel(path), "invalid JSON: {}".format(exc))
            continue
        libraries = data.get("libraries", []) if isinstance(data, dict) else []
        for lib in libraries:
            name = lib.get("name", "")
            match = log4j_re.search(name)
            if not match:
                continue
            artifact, version = match.group(1), match.group(2)
            parts = re.split(r"[.\-]", version)
            nums = []
            for part in parts[:3]:
                if part.isdigit():
                    nums.append(int(part))
                else:
                    break
            while len(nums) < 3:
                nums.append(0)
            if tuple(nums) < min_java6_safe or "beta" in version or "alpha" in version:
                fail(rel(path), "vulnerable {} version {}".format(artifact, version))


def check_xml():
    for path in sorted(glob.glob(os.path.join(ROOT, "**", "*.xml"), recursive=True)):
        try:
            ET.parse(path)
        except (ET.ParseError, OSError) as exc:
            fail(rel(path), "invalid XML: {}".format(exc))


FORBIDDEN = [
    ("oss.sonatype.org", "retired OSSRH repository (EOL 2025-06-30)"),
    ("http://files.minecraftforge.net", "plaintext MinecraftForge endpoint"),
    ("ForgeGradle:1.2-SNAPSHOT", "unpinned ForgeGradle snapshot"),
    ("import org.apache.logging.log4j.core.helpers.Integers", "Log4j-core internal class removed in 2.3.1"),
    ("http://files.minecraftforge.net/maven/net/minecraftforge/forge/promotions_slim.json",
     "plaintext version check"),
]


def check_forbidden_patterns():
    extensions = ("*.java", "*.gradle", "*.json", "*.xml", "*.cfg", "*.properties")
    paths = []
    for ext in extensions:
        paths.extend(glob.glob(os.path.join(ROOT, "**", ext), recursive=True))
    for path in sorted(set(paths)):
        try:
            with open(path, encoding="utf-8") as fh:
                text = fh.read()
        except (UnicodeDecodeError, OSError):
            continue
        for pattern, reason in FORBIDDEN:
            if pattern in text:
                fail(rel(path), "{} ({})".format(reason, pattern))


def check_patches():
    for pattern in ("*.patch", "*.patch.2"):
        for path in sorted(glob.glob(os.path.join(ROOT, "**", pattern), recursive=True)):
            if os.path.getsize(path) == 0:
                fail(rel(path), "empty patch file")
            else:
                with open(path, encoding="utf-8", errors="replace") as fh:
                    first = fh.readline()
                if not (first.startswith("--- ") or first.startswith("diff ")):
                    fail(rel(path), "missing unified diff header")


def java_delimiters_balance(text):
    """Lightweight lexer: strip comments/strings/chars, check () {} [] balance."""
    stack = []
    pairs = {")": "(", "}": "{", "]": "["}
    i, n = 0, len(text)
    while i < n:
        ch = text[i]
        if ch == "/" and i + 1 < n and text[i + 1] == "/":
            i = text.find("\n", i + 2)
            if i == -1:
                break
        elif ch == "/" and i + 1 < n and text[i + 1] == "*":
            end = text.find("*/", i + 2)
            if end == -1:
                return "unterminated block comment"
            i = end + 2
        elif ch in "\"'":
            quote = ch
            i += 1
            while i < n and text[i] != quote:
                if text[i] == "\\":
                    i += 1
                i += 1
            if i >= n:
                return "unterminated literal"
            i += 1
        elif ch in "({[":
            stack.append((ch, i))
            i += 1
        elif ch in ")}]":
            if not stack or stack[-1][0] != pairs[ch]:
                return "unexpected '{}'".format(ch)
            stack.pop()
            i += 1
        else:
            i += 1
    if stack:
        return "unclosed '{}'".format(stack[-1][0])
    return None


def check_java():
    for path in sorted(glob.glob(os.path.join(ROOT, "**", "*.java"), recursive=True)):
        try:
            with open(path, encoding="utf-8") as fh:
                text = fh.read()
        except (UnicodeDecodeError, OSError):
            continue
        problem = java_delimiters_balance(text)
        if problem:
            fail(rel(path), problem)


LEGACY_LIBRARIES = (
    "io.netty:netty-all:4.0.10.Final",
    "com.google.guava:guava:15.0",
    "org.apache.commons:commons-compress:1.8.1",
    "org.apache.httpcomponents:httpclient:4.3.3",
    "com.google.code.gson:gson:2.2.4",
    "com.mojang:authlib:1.5.21",
)


def warn_legacy_libraries():
    """Informational only: these need runtime verification before bumping."""
    found = set()
    for path in sorted(glob.glob(os.path.join(ROOT, "fml", "jsons", "1.7.10*.json"))):
        with open(path, encoding="utf-8") as fh:
            data = json.load(fh)
        for lib in data.get("libraries", []):
            if lib.get("name") in LEGACY_LIBRARIES:
                found.add(lib["name"])
    for name in sorted(found):
        print("WARNING: legacy runtime dependency {} (see SECURITY.md)".format(name))


def check_release_version():
    forge_version = os.path.join(ROOT, "src", "main", "java", "net", "minecraftforge", "common", "ForgeVersion.java")
    with open(forge_version, encoding="utf-8") as fh:
        text = fh.read()
    expected = {"majorVersion": 31, "minorVersion": 0, "revisionVersion": 0, "buildVersion": 0}
    for name, value in expected.items():
        match = re.search(r"public static final int\s+" + name + r"\s*=\s*(\d+)\s*;", text)
        if not match or int(match.group(1)) != value:
            fail(rel(forge_version), "expected {} = {}, got {}".format(
                name, value, match.group(1) if match else "missing"))
    gradle = os.path.join(ROOT, "build.gradle")
    with open(gradle, encoding="utf-8") as fh:
        if "version = 'v31'" not in fh.read():
            fail(rel(gradle), "expected release version = 'v31'")


def main():
    check_release_version()
    check_json_and_dependencies()
    check_xml()
    check_forbidden_patterns()
    check_patches()
    check_java()
    warn_legacy_libraries()
    if errors:
        print("Validation FAILED ({} problems):".format(len(errors)))
        for err in errors[:50]:
            print("  - " + err)
        if len(errors) > 50:
            print("  ... and {} more".format(len(errors) - 50))
        return 1
    print("Validation OK: JSON, XML, patches, Java delimiters and security baselines.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
