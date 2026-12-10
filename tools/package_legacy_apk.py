#!/usr/bin/env python3
"""Combine the rebuilt app code with the supplied APK's resources, assets and license library."""

import argparse
import os
import re
import shutil
import struct
import subprocess
import tempfile
import zipfile
from pathlib import Path


SIGNATURE_SUFFIXES = (".SF", ".RSA", ".DSA", ".EC")


def run(command):
    print("+", " ".join(str(part) for part in command), flush=True)
    subprocess.run([str(part) for part in command], check=True)


def is_old_signature(name):
    upper = name.upper()
    if not upper.startswith("META-INF/"):
        return False
    leaf = upper.rsplit("/", 1)[-1]
    return leaf == "MANIFEST.MF" or leaf.endswith(SIGNATURE_SUFFIXES)


def extract_entry(archive, entry, target):
    with archive.open(entry, "r") as source, open(target, "wb") as destination:
        shutil.copyfileobj(source, destination)


def resource_id(aapt, apk, resource_type, name):
    output = subprocess.check_output([str(aapt), "dump", "resources", str(apk)], text=True)
    pattern = re.compile(r"resource 0x([0-9a-fA-F]{8}) [^\n]*:" +
                         re.escape(resource_type) + r"/" + re.escape(name) + r"(?=[:\s])")
    match = pattern.search(output)
    if not match:
        raise RuntimeError("Could not find resource ID for " + resource_type + "/" + name + " in " + str(apk))
    return int(match.group(1), 16)


def remap_manifest_resources(manifest, mappings):
    pending = []
    for index, (generated_id, original_id, label) in enumerate(mappings):
        generated = struct.pack("<I", generated_id)
        sentinel_id = 0x7e000001 + index
        sentinel = struct.pack("<I", sentinel_id)
        if generated_id == original_id:
            continue
        count = manifest.count(generated)
        if count != 1:
            raise RuntimeError("Expected one Manifest reference to " + label +
                               ", found " + str(count))
        manifest = manifest.replace(generated, sentinel)
        pending.append((sentinel, struct.pack("<I", original_id), generated_id, original_id, label))
    for sentinel, original, generated_id, original_id, label in pending:
        manifest = manifest.replace(sentinel, original)
        print("Remapped Manifest resource " + label + ": 0x%08x -> 0x%08x" %
              (generated_id, original_id))
    return manifest


def patch_legacy_license_service_intent(original_dex, temporary, java, smali_classpath):
    """Make the preserved Play LVL bind explicit for targetSdk 21 and later."""
    smali_dir = temporary / "legacy-smali"
    run([java, "-cp", smali_classpath,
         "com.android.tools.smali.baksmali.Main", "disassemble",
         "--output", smali_dir, original_dex])

    license_client = smali_dir / "a" / "a" / "a" / "a" / "a" / "i.smali"
    source = license_client.read_text(encoding="utf-8")
    marker = "    invoke-direct {v2, v3}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V\n"
    replacement = marker + (
        "\n"
        "    const-string v4, \"com.android.vending\"\n"
        "    invoke-virtual {v2, v4}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;\n"
    )
    if source.count(marker) != 1:
        raise RuntimeError("Expected one legacy Play LVL service Intent constructor in " + str(license_client))
    license_client.write_text(source.replace(marker, replacement), encoding="utf-8")

    patched_dex = temporary / "legacy-patched.dex"
    run([java, "-cp", smali_classpath,
         "com.android.tools.smali.smali.Main", "assemble",
         "--output", patched_dex, smali_dir])
    if not patched_dex.is_file():
        raise RuntimeError("Smali did not produce the patched legacy DEX")
    return patched_dex


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--built-apk", required=True, type=Path)
    parser.add_argument("--original-apk", required=True, type=Path)
    parser.add_argument("--output-apk", required=True, type=Path)
    parser.add_argument("--sdk-dir", required=True, type=Path)
    parser.add_argument("--smali-classpath", required=True)
    args = parser.parse_args()

    build_tools = args.sdk_dir / "build-tools" / "36.0.0"
    d8 = build_tools / "d8"
    zipalign = build_tools / "zipalign"
    apksigner = build_tools / "apksigner"
    aapt = build_tools / "aapt"
    keytool = Path(os.environ.get("JAVA_HOME", "")) / "bin" / "keytool"
    java = Path(os.environ.get("JAVA_HOME", "")) / "bin" / "java"
    if not keytool.exists():
        keytool = Path(shutil.which("keytool") or "keytool")
    if not java.exists():
        java = Path(shutil.which("java") or "java")
    for tool in (d8, zipalign, apksigner, aapt):
        if not tool.exists():
            raise FileNotFoundError("Required Android Build Tools executable is missing: " + str(tool))
    for file in (args.built_apk, args.original_apk):
        if not file.is_file():
            raise FileNotFoundError("APK input is missing: " + str(file))

    args.output_apk.parent.mkdir(parents=True, exist_ok=True)
    keystore = args.original_apk.parent / ".local-signing" / "nagisa-debug.keystore"
    keystore.parent.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix="nagisa-merge-") as temporary:
        temporary = Path(temporary)
        original_dex = temporary / "original.dex"
        rebuilt_dex = temporary / "rebuilt.dex"
        merged_dir = temporary / "merged"
        merged_dir.mkdir()
        unsigned_apk = temporary / "combined-unsigned.apk"
        aligned_apk = temporary / "combined-aligned.apk"

        with zipfile.ZipFile(args.original_apk) as original, zipfile.ZipFile(args.built_apk) as rebuilt:
            if "classes.dex" not in original.namelist() or "classes.dex" not in rebuilt.namelist():
                raise RuntimeError("Expected exactly one primary DEX in both input APKs")
            extract_entry(original, "classes.dex", original_dex)
            extract_entry(rebuilt, "classes.dex", rebuilt_dex)
            patched_original_dex = patch_legacy_license_service_intent(
                original_dex, temporary, java, args.smali_classpath)

            resource_mappings = []
            for resource_type, name, label in (
                    ("drawable", "icon", "application icon"),
                    ("xml", "wallpaper", "WallpaperService metadata")):
                generated_id = resource_id(aapt, args.built_apk, resource_type, name)
                original_id = resource_id(aapt, args.original_apk, resource_type, name)
                resource_mappings.append((generated_id, original_id, label))
            rebuilt_manifest = remap_manifest_resources(
                rebuilt.read("AndroidManifest.xml"), resource_mappings)

            run([d8, "--min-api", "7", "--output", merged_dir, patched_original_dex, rebuilt_dex])
            merged_dex = merged_dir / "classes.dex"
            if not merged_dex.is_file():
                raise RuntimeError("D8 did not produce the merged classes.dex")

            with zipfile.ZipFile(unsigned_apk, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as output:
                written = set()
                for item in original.infolist():
                    name = item.filename
                    if name in ("AndroidManifest.xml", "resources.arsc", "classes.dex") or is_old_signature(name):
                        continue
                    if name in written:
                        continue
                    output.writestr(item, original.read(name))
                    written.add(name)

                for name in ("AndroidManifest.xml",):
                    output.writestr(name, rebuilt_manifest, compress_type=zipfile.ZIP_DEFLATED)
                    written.add(name)
                output.writestr("resources.arsc", original.read("resources.arsc"), compress_type=zipfile.ZIP_STORED)
                output.writestr("classes.dex", merged_dex.read_bytes(), compress_type=zipfile.ZIP_STORED)

        run([zipalign, "-f", "-p", "4", unsigned_apk, aligned_apk])
        if not keystore.exists():
            run([
                keytool, "-genkeypair", "-noprompt", "-storetype", "PKCS12",
                "-keystore", keystore, "-storepass", "android", "-keypass", "android",
                "-alias", "androiddebugkey", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "10000", "-dname", "CN=Android Debug,O=Android,C=US"
            ])
        run([
            apksigner, "sign", "--ks", keystore, "--ks-key-alias", "androiddebugkey",
            "--ks-pass", "pass:android", "--key-pass", "pass:android",
            "--out", args.output_apk, aligned_apk
        ])
        run([apksigner, "verify", "--verbose", args.output_apk])

    print("Created installable debug APK with Android 17-compatible LVL service binding:", args.output_apk)
    print("The APK is signed with a local debug key and cannot update an install signed with the original developer key.")


if __name__ == "__main__":
    main()
