"""Run with Python 3 before push and optionally with the built IPA as argument."""
import plistlib
import sys
import zipfile
from pathlib import Path

src = Path(__file__).resolve().parents[1] / "iosApp/AllThis/PrivacyInfo.xcprivacy"
manifest = plistlib.loads(src.read_bytes())
if (manifest["NSPrivacyTracking"] is not False or manifest["NSPrivacyTrackingDomains"] != []
        or manifest["NSPrivacyCollectedDataTypes"] != []):
    raise ValueError("Privacy policy changed: review required")
rows = manifest["NSPrivacyAccessedAPITypes"]
if not isinstance(rows, list) or not rows:
    raise ValueError("Missing API categories")
seen = set()
for row in rows:
    key = row["NSPrivacyAccessedAPIType"]
    reasons = row["NSPrivacyAccessedAPITypeReasons"]
    if (key in seen or not key.startswith("NSPrivacyAccessedAPICategory")
            or not isinstance(reasons, list) or not reasons
            or not all(isinstance(r, str) and r.strip() for r in reasons)):
        raise ValueError("Invalid API category or reasons")
    seen.add(key)
for ipa in sys.argv[1:]:
    with zipfile.ZipFile(ipa) as z:
        name = "Payload/AllThis.app/PrivacyInfo.xcprivacy"
        if z.namelist().count(name) != 1 or z.getinfo(name).file_size > 1048576:
            raise ValueError("Missing, oversized or duplicate app privacy manifest")
        if plistlib.loads(z.read(name)) != manifest:
            raise ValueError("IPA privacy manifest differs from source")
print("OK", len(seen), "categories,", len(sys.argv)-1, "IPA files")
