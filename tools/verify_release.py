#!/usr/bin/env python3
"""Verify Orbit-Drive Gradle build outputs without requiring a device or secrets.

Matches the current single-variant Gradle layout (no product flavors):
  - Default Play-safe build: ENABLE_SCREEN_CONTROL = false, ALLOW_DYNAMIC_SO_DOWNLOAD = false
  - Debug/test build:        app/build/outputs/apk/debug/app-debug.apk (debugConfig)
  - Release build:           app/build/outputs/apk/release/app-release.apk
                             app/build/outputs/bundle/release/app-release.aab

Usage:
  python3 tools/verify_release.py --mode debug
  python3 tools/verify_release.py --mode release [--expected-signer-sha256 <hex>] [--require-elf]
  python3 tools/verify_release.py --mode ci
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "app" / "build"
OUTPUTS = BUILD / "outputs"

# Restricted permissions and services that must NEVER appear in the default Play-safe build.
BLOCKED_PLAY_PERMISSIONS = (
    "SYSTEM_ALERT_WINDOW",
    "BIND_ACCESSIBILITY_SERVICE",
    "BIND_NOTIFICATION_LISTENER_SERVICE",
    "FOREGROUND_SERVICE_MEDIA_PROJECTION",
    "SEND_SMS",
    "READ_SMS",
    "RECEIVE_SMS",
    "CALL_PHONE",
    "READ_CONTACTS",
    "READ_MEDIA_IMAGES",
    "READ_MEDIA_VIDEO",
    "READ_MEDIA_AUDIO",
    "READ_EXTERNAL_STORAGE",
    "WRITE_EXTERNAL_STORAGE",
    "MANAGE_EXTERNAL_STORAGE",
    "QUERY_ALL_PACKAGES",
    "REQUEST_INSTALL_PACKAGES",
)
BLOCKED_PLAY_SERVICES = {
    "OverlayService",
    "OrbitDriveAccessibilityService",
    "OrbitDriveNotificationService",
    "MediaProjectionForegroundService",
}


def run(*args: str | Path) -> str:
    return subprocess.check_output([str(a) for a in args], encoding="utf-8", stderr=subprocess.STDOUT)


def require(ok: bool, message: str) -> None:
    if not ok:
        raise RuntimeError(message)


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def find_sdk(explicit: str | None) -> Path | None:
    candidate = explicit or os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME")
    if candidate:
        path = Path(candidate)
        if path.is_dir():
            return path
    return None


def find_build_tools(sdk: Path | None) -> Path | None:
    if not sdk or not (sdk / "build-tools").is_dir():
        return None
    preferred = sdk / "build-tools" / "36.0.0"
    if preferred.is_dir():
        return preferred
    versions = sorted(p for p in (sdk / "build-tools").iterdir() if p.is_dir())
    return versions[-1] if versions else None


def find_readelf(sdk: Path | None) -> Path | None:
    if not sdk:
        return None
    matches = sorted(sdk.glob("ndk/*/toolchains/llvm/prebuilt/*/bin/llvm-readelf"))
    return matches[-1] if matches else None


def verify_unit_tests(report: dict, required: bool) -> None:
    result_dir = BUILD / "test-results" / "testDebugUnitTest"
    xmls = sorted(result_dir.glob("TEST-*.xml")) if result_dir.is_dir() else []
    if not xmls:
        if required:
            raise RuntimeError(f"No unit test results found under {result_dir}")
        report["unit_tests"] = {"status": "NOT_VERIFIED", "reason": "test results not present"}
        return
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    for xml_path in xmls:
        root = ET.parse(xml_path).getroot()
        suites = [root] if root.tag == "testsuite" else list(root.iter("testsuite"))
        for suite in suites:
            for key in totals:
                totals[key] += int(suite.get(key, 0))
    require(totals["tests"] > 0, f"Expected >0 unit tests, got {totals}")
    require(totals["failures"] == 0 and totals["errors"] == 0, f"Unit test failures detected: {totals}")
    totals["status"] = "PASS"
    report["unit_tests"] = totals


def verify_build_config(variant: str, report: dict, required: bool) -> None:
    bc = BUILD / "generated" / "source" / "buildConfig" / variant / "ai" / "orbitdrive" / "agent" / "BuildConfig.java"
    if not bc.is_file():
        if required:
            raise RuntimeError(f"Missing BuildConfig: {bc}")
        report.setdefault("build_config", {})[variant] = {"status": "NOT_VERIFIED"}
        return
    text = bc.read_text(encoding="utf-8")
    dyn = "ALLOW_DYNAMIC_SO_DOWNLOAD = false" in text
    sc = "ENABLE_SCREEN_CONTROL = false" in text
    require(dyn, f"{bc}: ALLOW_DYNAMIC_SO_DOWNLOAD must be false for Play-safe build")
    require(sc, f"{bc}: ENABLE_SCREEN_CONTROL must be false for default Play-safe build")
    report.setdefault("build_config", {})[variant] = {
        "status": "PASS",
        "ALLOW_DYNAMIC_SO_DOWNLOAD": False,
        "ENABLE_SCREEN_CONTROL": False,
    }


def verify_manifest(variant: str, report: dict, required: bool) -> None:
    cap = variant[0].upper() + variant[1:]
    mf = BUILD / "intermediates" / "merged_manifests" / variant / f"process{cap}Manifest" / "AndroidManifest.xml"
    if not mf.is_file():
        if required:
            raise RuntimeError(f"Missing merged manifest: {mf}")
        report.setdefault("manifests", {})[variant] = {"status": "NOT_VERIFIED"}
        return
    raw = mf.read_text(encoding="utf-8")
    found_blocked = [p for p in BLOCKED_PLAY_PERMISSIONS if p in raw]
    require(not found_blocked, f"Restricted permissions leaked into {variant} manifest: {found_blocked}")
    doc = ET.fromstring(raw)
    ns = "{http://schemas.android.com/apk/res/android}name"
    permissions = sorted(filter(None, (el.get(ns) for el in doc.findall("uses-permission"))))
    services = [el.get(ns) or "" for el in doc.iter("service")]
    leaked_services = sorted(s for s in services if s.split(".")[-1] in BLOCKED_PLAY_SERVICES)
    require(not leaked_services, f"Restricted services leaked into {variant} manifest: {leaked_services}")
    require("android.permission.RECORD_AUDIO" in permissions, f"Missing RECORD_AUDIO in {variant} manifest")
    report.setdefault("manifests", {})[variant] = {
        "status": "PASS",
        "permissions": permissions,
        "services": sorted(services),
    }


def verify_lint(variant: str, report: dict, required: bool) -> None:
    lint_xml = BUILD / "reports" / f"lint-results-{variant}.xml"
    if not lint_xml.is_file():
        if required:
            raise RuntimeError(f"Missing lint report: {lint_xml}")
        report["lint"] = {"status": "NOT_VERIFIED", "path": str(lint_xml.relative_to(ROOT))}
        return
    root = ET.parse(lint_xml).getroot()
    issues = list(root.iter("issue"))
    counts = {sev: sum(i.get("severity") == sev for i in issues) for sev in ("Error", "Fatal", "Warning", "Information")}
    watched = {
        ident: sum(i.get("id") == ident for i in issues)
        for ident in ("SetWorldReadable", "DrawAllocation", "StaticFieldLeak", "DataExtractionRules", "UnsafeDynamicallyLoadedCode")
    }
    counts["watched"] = watched
    require(counts["Error"] == 0 and counts["Fatal"] == 0, f"Lint errors detected: {counts}")
    require(not any(watched.values()), f"Watched lint issues detected: {watched}")
    counts["variant"] = variant
    counts["status"] = "PASS"
    report["lint"] = counts


def verify_r8_mapping(report: dict, required: bool) -> None:
    candidates = [
        OUTPUTS / "mapping" / "release" / "mapping.txt",
        BUILD / "intermediates" / "mapping" / "release" / "minifyReleaseWithR8" / "mapping.txt",
    ]
    mapping = next((p for p in candidates if p.is_file()), None)
    if mapping is None:
        if required:
            raise RuntimeError(f"Missing R8 mapping file (checked {candidates})")
        report["r8"] = {"status": "NOT_VERIFIED"}
        return
    text = mapping.read_text(encoding="utf-8")
    bridge = "ai.orbitdrive.agent.holo.OrbitDriveHoloOverlayManager$HoloJsBridge"
    require(f"{bridge} -> {bridge}:" in text, "R8 removed or obfuscated HoloJsBridge")
    methods = ["dismissOverlay", "setTouchPassThrough", "triggerCloudAiHologram", "saveStandaloneHtml"]
    section = text.split(f"{bridge} -> {bridge}:", 1)[1].split("\nai.", 1)[0][:20000]
    for method in methods:
        require(f" -> {method}\n" in section, f"R8 missing HoloJsBridge method: {method}")
    groups = {}
    for group in ("$$serializer", "com.google.ai.edge.litertlm.", "com.google.mlkit."):
        matches = [line for line in text.splitlines() if group in line and line.endswith(":") and " -> " in line and not line.startswith(" ")]
        kept = sum(line.split(" -> ")[0] == line.split(" -> ")[1][:-1] for line in matches)
        require(kept > 0, f"R8 kept 0 classes for {group}")
        groups[group] = kept
    report["r8"] = {
        "status": "PASS",
        "mapping_file": str(mapping.relative_to(ROOT)),
        "mapping_bytes": mapping.stat().st_size,
        "bridge_methods": methods,
        "kept_classes": groups,
    }


import struct

EXPECTED_ELF_ARCH = {
    "arm64-v8a": (2, 183),     # ELF64, EM_AARCH64
    "x86_64": (2, 62),         # ELF64, EM_X86_64
    "armeabi-v7a": (1, 40),    # ELF32, EM_ARM
    "x86": (1, 3),             # ELF32, EM_386
}


def parse_elf_metadata(data: bytes) -> tuple[int, int, list[int]]:
    """Return (ei_class, e_machine, [PT_LOAD p_align values]) from raw ELF bytes."""
    require(len(data) >= 52 and data[:4] == b"\x7fELF", "Invalid ELF header")
    ei_class = data[4]
    ei_data = data[5]
    require(ei_class in (1, 2) and ei_data in (1, 2), f"Unsupported ELF class/endian: {ei_class}/{ei_data}")
    endian = "<" if ei_data == 1 else ">"
    pt_load = 1
    loads: list[int] = []
    if ei_class == 2:  # ELF64
        e_machine, _, _, e_phoff = struct.unpack_from(endian + "HIQQ", data, 18)
        e_phentsize, e_phnum = struct.unpack_from(endian + "HH", data, 54)
        for i in range(e_phnum):
            off = e_phoff + i * e_phentsize
            p_type, _, _, _, _, _, _, p_align = struct.unpack_from(endian + "IIQQQQQQ", data, off)
            if p_type == pt_load:
                loads.append(p_align)
    else:  # ELF32
        e_machine, _, _, e_phoff = struct.unpack_from(endian + "HIII", data, 18)
        e_phentsize, e_phnum = struct.unpack_from(endian + "HH", data, 42)
        for i in range(e_phnum):
            off = e_phoff + i * e_phentsize
            p_type, _, _, _, _, _, _, p_align = struct.unpack_from(endian + "IIIIIIII", data, off)
            if p_type == pt_load:
                loads.append(p_align)
    return ei_class, e_machine, loads


def inspect_elf_alignment(package: Path, readelf: Path | None) -> dict:
    is_apk = package.suffix.lower() == ".apk"
    with tempfile.TemporaryDirectory() as tmp, ZipFile(package) as archive:
        so_infos = [info for info in archive.infolist() if info.filename.endswith(".so")]
        has_litert = any(info.filename.endswith("/liblitertlm_jni.so") for info in so_infos)
        libs: dict[str, dict] = {}
        for info in sorted(so_infos, key=lambda i: i.filename):
            entry = info.filename
            raw = archive.read(entry)
            ei_class, e_machine, py_loads = parse_elf_metadata(raw)
            require(bool(py_loads) and min(py_loads) >= 16384, f"16KB ELF PT_LOAD alignment failed for {entry}: {py_loads}")
            # Cross-check directory ABI matches ELF architecture when path is lib/<abi>/*.so or base/lib/<abi>/*.so
            parts = Path(entry).parts
            abi = parts[-2] if len(parts) >= 2 else ""
            if abi in EXPECTED_ELF_ARCH:
                require(
                    (ei_class, e_machine) == EXPECTED_ELF_ARCH[abi],
                    f"ELF ABI mismatch for {entry}: expected {EXPECTED_ELF_ARCH[abi]}, got {(ei_class, e_machine)}",
                )
            if is_apk:
                require(info.compress_type == 0, f"Native lib in APK must be uncompressed (ZIP_STORED) for 16KB mmap: {entry}")
            if readelf is not None:
                so_path = Path(tmp) / "lib.so"
                so_path.write_bytes(raw)
                ndk_loads = [
                    int(line.split()[-1], 16)
                    for line in run(readelf, "-W", "-l", so_path).splitlines()
                    if line.lstrip().startswith("LOAD ")
                ]
                require(ndk_loads == py_loads, f"llvm-readelf mismatch for {entry}: py={py_loads} ndk={ndk_loads}")
            libs[entry] = {
                "abi": abi,
                "elf_class": "ELF64" if ei_class == 2 else "ELF32",
                "e_machine": e_machine,
                "bytes": len(raw),
                "zip_stored": info.compress_type == 0,
                "pt_load_count": len(py_loads),
                "min_align": hex(min(py_loads)),
            }
        return {
            "status": "PASS",
            "verifier": "python-elf+llvm-readelf" if readelf is not None else "python-elf",
            "so_count": len(so_infos),
            "has_litertlm_jni": has_litert,
            "elf_libs": libs,
        }


def verify_checksum_file(checksum_file: Path, packages: dict[str, Path], report: dict) -> None:
    if not checksum_file.is_file():
        report["checksums"] = {"status": "NOT_VERIFIED", "file": str(checksum_file)}
        return
    entries: dict[str, str] = {}
    for line in checksum_file.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line:
            continue
        parts = line.split(None, 1)
        require(len(parts) == 2 and re.fullmatch(r"[0-9a-fA-F]{64}", parts[0]), f"Malformed checksum line: {line}")
        entries[Path(parts[1].lstrip("*")).name] = parts[0].lower()
    verified = {}
    for label, pkg in packages.items():
        actual = sha256_file(pkg)
        expected = entries.get(pkg.name)
        require(expected == actual, f"SHA-256 mismatch for {label} ({pkg.name}): expected {expected}, got {actual}")
        verified[pkg.name] = actual
    report["checksums"] = {"status": "PASS", "verified": verified}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", choices=("debug", "release", "ci"), default="release")
    parser.add_argument("--sdk", default=None, help="Android SDK path (defaults to ANDROID_SDK_ROOT/ANDROID_HOME)")
    parser.add_argument("--expected-signer-sha256", default=None, help="Expected upload cert SHA-256 (release mode)")
    parser.add_argument("--keystore", default=None, help="Optional upload keystore path for jarsigner -strict trust verification")
    parser.add_argument("--keystore-password-env", default="ORBITDRIVE_KEYSTORE_PASSWORD", help="Env var holding keystore password (used with --keystore)")
    parser.add_argument("--checksums", default=str(ROOT / "release-checksums.sha256"))
    parser.add_argument("--require-elf", action="store_true", help="Fail if 16 KB ELF PT_LOAD alignment verification does not pass (pure-Python parser + llvm-readelf cross-check when NDK is present)")
    args = parser.parse_args()

    sdk = find_sdk(args.sdk)
    bt = find_build_tools(sdk)
    readelf = find_readelf(sdk)

    report: dict = {"mode": args.mode, "packages": {}}

    if args.mode == "debug":
        verify_unit_tests(report, required=False)
        verify_build_config("debug", report, required=True)
        verify_manifest("debug", report, required=True)
        verify_lint("debug", report, required=False)
        apk = OUTPUTS / "apk" / "debug" / "app-debug.apk"
        require(apk.is_file(), f"Missing debug APK: {apk}")
        pkg_info = {"bytes": apk.stat().st_size, "sha256": sha256_file(apk)}
        if bt and (bt / "apksigner").is_file():
            out = run(bt / "apksigner", "verify", "--verbose", "--print-certs", apk)
            m = re.search(r"certificate SHA-256 digest:\s*([0-9A-Fa-f]+)", out)
            if m:
                pkg_info["signer_sha256"] = m.group(1).lower()
            pkg_info["signature_verified"] = True
        else:
            pkg_info["signature_verified"] = False
        pkg_info["elf"] = inspect_elf_alignment(apk, readelf)
        if args.require_elf:
            require(pkg_info["elf"]["status"] == "PASS", "16 KB ELF alignment verification failed")
        report["packages"]["debug_apk"] = pkg_info

    elif args.mode == "ci":
        verify_unit_tests(report, required=False)
        verify_build_config("debug", report, required=False)
        verify_manifest("debug", report, required=False)
        verify_lint("debug", report, required=False)
        verify_r8_mapping(report, required=False)

    else:  # release
        verify_unit_tests(report, required=True)
        verify_build_config("release", report, required=True)
        verify_manifest("release", report, required=True)
        lint_variant = "release" if (BUILD / "reports" / "lint-results-release.xml").is_file() else "debug"
        verify_lint(lint_variant, report, required=True)
        verify_r8_mapping(report, required=True)

        apk = OUTPUTS / "apk" / "release" / "app-release.apk"
        aab = OUTPUTS / "bundle" / "release" / "app-release.aab"
        require(apk.is_file(), f"Missing release APK: {apk}")
        require(aab.is_file(), f"Missing release AAB: {aab}")
        require(bt is not None and (bt / "apksigner").is_file(), "apksigner not found in ANDROID_SDK_ROOT/build-tools")

        apk_sig = run(bt / "apksigner", "verify", "--verbose", "--print-certs", apk)
        require("CN=Android Debug" not in apk_sig, "Release APK MUST NOT be signed with Android Debug certificate")
        apk_digest_match = re.search(r"certificate SHA-256 digest:\s*([0-9A-Fa-f]+)", apk_sig)
        require(apk_digest_match is not None, "Could not parse APK signer SHA-256")
        apk_signer = apk_digest_match.group(1).lower()

        js_cmd = ["jarsigner", "-verify", "-strict"]
        if args.keystore:
            ks_path = Path(args.keystore)
            require(ks_path.is_file(), f"Keystore file not found: {ks_path}")
            require(bool(os.environ.get(args.keystore_password_env)), f"Missing password env var: {args.keystore_password_env}")
            js_cmd.extend(["-keystore", str(ks_path), "-storepass:env", args.keystore_password_env])
        js_cmd.append(str(aab))
        js_proc = subprocess.run(js_cmd, encoding="utf-8", stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        aab_verify = js_proc.stdout or ""
        if args.keystore:
            require(js_proc.returncode == 0, f"Release AAB failed strict jarsigner verification (rc={js_proc.returncode}):\n{aab_verify}")
            require("jar verified." in aab_verify.lower(), f"Release AAB jarsigner output unexpected:\n{aab_verify}")
        else:
            # Self-signed Android upload certificates trigger jarsigner -strict bit 0x04 (chain not
            # validated). Allow rc==4 ONLY when an explicit --expected-signer-sha256 pins trust and
            # the certificate is self-signed with zero other error bits (e.g., 1=tampered, 16=unsigned).
            self_signed_only = (
                js_proc.returncode == 4
                and bool(args.expected_signer_sha256)
                and "jar verified" in aab_verify.lower()
                and "signer certificate is self-signed" in aab_verify.lower()
            )
            require(
                js_proc.returncode == 0 or self_signed_only,
                f"Release AAB failed jarsigner verification (rc={js_proc.returncode}):\n{aab_verify}",
            )
        aab_cert = run("keytool", "-printcert", "-jarfile", aab)
        require("CN=Android Debug" not in aab_cert, "Release AAB MUST NOT be signed with Android Debug certificate")
        aab_digest_match = re.search(r"SHA256:\s*([0-9A-Fa-f:]+)", aab_cert)
        require(aab_digest_match is not None, "Could not parse AAB signer SHA-256")
        aab_signer = aab_digest_match.group(1).replace(":", "").lower()

        require(apk_signer == aab_signer, f"Signer mismatch: APK={apk_signer} AAB={aab_signer}")
        if args.expected_signer_sha256:
            expected = args.expected_signer_sha256.replace(":", "").lower()
            require(apk_signer == expected, f"Release signer {apk_signer} != expected upload cert {expected}")

        if (bt / "zipalign").is_file():
            run(bt / "zipalign", "-c", "-P", "16", "4", apk)
            zipalign_ok = True
        else:
            zipalign_ok = False

        if (bt / "aapt2").is_file():
            perm_dump = run(bt / "aapt2", "dump", "permissions", apk)
            leaked = [p for p in BLOCKED_PLAY_PERMISSIONS if p in perm_dump]
            require(not leaked, f"Restricted permissions found in release APK: {leaked}")

        apk_elf = inspect_elf_alignment(apk, readelf)
        aab_elf = inspect_elf_alignment(aab, readelf)
        if args.require_elf:
            require(apk_elf["status"] == "PASS" and aab_elf["status"] == "PASS", "ELF alignment verification required")

        report["packages"]["release_apk"] = {
            "bytes": apk.stat().st_size,
            "sha256": sha256_file(apk),
            "signer_sha256": apk_signer,
            "zipalign_16kb": zipalign_ok,
            "elf": apk_elf,
        }
        report["packages"]["release_aab"] = {
            "bytes": aab.stat().st_size,
            "sha256": sha256_file(aab),
            "signer_sha256": aab_signer,
            "jar_verified": True,
            "elf": aab_elf,
        }
        verify_checksum_file(Path(args.checksums), {"release_apk": apk, "release_aab": aab}, report)

    dest = BUILD / "reports" / "OrbitDrive-release.json"
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {dest}")
    print(json.dumps(report, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
