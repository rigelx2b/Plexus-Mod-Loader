"""Check the SHA-1 pins used by the Prism export against the published Maven sidecars."""
import argparse
import json
import re
import sys
from http.client import HTTPException
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen
from zipfile import BadZipFile, ZipFile


INDEX = "META-INF/plexusmodloader/installer.json"
PLEXUS = "https://www.plexusmc.net/maven/"
CENTRAL = "https://repo1.maven.org/maven2/"
SHA1 = re.compile(r"[0-9a-fA-F]{40}")


def check_library(library):
    group, artifact, version, *_ = library["name"].split(":")
    path = library["path"]
    if not group or not artifact or not version or not path.endswith(".jar") or any(
        part in ("", ".", "..") for part in path.split("/")
    ):
        raise ValueError("invalid Maven coordinate or JAR path")
    expected = library["sha1"]
    if not SHA1.fullmatch(expected):
        raise ValueError("invalid installer SHA-1")
    # Use the same group boundary and path as PrismInstanceFiles.downloadUrl.
    base = PLEXUS if group == "dev.plexusmodloader" or group.startswith("dev.plexusmodloader.") else CENTRAL
    url = base + quote(path, safe="/+") + ".sha1"
    request = Request(url, headers={"User-Agent": "PlexusModLoader-ReleaseCheck/1.0"})
    with urlopen(request, timeout=20) as response:
        sidecar = response.read(257)
    if len(sidecar) > 256:
        raise ValueError("oversized SHA-1 response")
    actual = sidecar.strip().decode("ascii")
    if not SHA1.fullmatch(actual):
        raise ValueError("invalid remote SHA-1")
    if actual.lower() != expected.lower():
        raise ValueError(f"installer {expected}, remote {actual}")
    return actual.lower()


def verify(jar):
    with ZipFile(jar) as archive:
        libraries = json.loads(archive.read(INDEX))["libraries"]
    if not isinstance(libraries, list) or not libraries:
        raise ValueError("installer.json must contain a non-empty libraries array")

    passed = True
    for index, library in enumerate(libraries, start=1):
        name = library.get("name", f"entry {index}") if isinstance(library, dict) else f"entry {index}"
        try:
            digest = check_library(library)
        except HTTPError as error:
            error.close()
            print(f"FAIL {name}  HTTP {error.code}")
        except (OSError, HTTPException, KeyError, TypeError, AttributeError, ValueError) as error:
            print(f"FAIL {name}  {error}")
        else:
            print(f"OK   {name}  {digest}")
            continue
        passed = False
    return passed


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", help="built PlexusModLoader installer JAR")
    try:
        sys.exit(0 if verify(parser.parse_args().jar) else 1)
    except (OSError, BadZipFile, KeyError, TypeError, ValueError) as error:
        sys.exit(f"Cannot read installer payload: {error}")
