"""Daily watch of the owner's public Luma profile for hosted-event changes.

Moved from saksi's luma-public check (2026-12-01). Fetches the public page,
hashes its visible text and compares against the previous run. The signed-in
registrations list stays an agent-side check, deliberately not in CI.
Standard library only.
"""
import hashlib, json, os, re, sys, urllib.request, datetime
from zoneinfo import ZoneInfo

OUT = "site/luma-profile.json"
WIB = ZoneInfo("Asia/Jakarta")
URL = "https://luma.com/user/irvanipy"


def main():
    now = datetime.datetime.now(WIB)
    old = {}
    try:
        with open(OUT) as f:
            old = json.load(f)
    except Exception:
        pass
    try:
        req = urllib.request.Request(URL, headers={"User-Agent": "Mozilla/5.0 (compatible; kapan-watch)"})
        with urllib.request.urlopen(req, timeout=30) as r:
            body = r.read().decode("utf-8", "replace")
            http_status = r.getcode()
        text = re.sub(r"<script[\s\S]*?</script>|<style[\s\S]*?</style>", " ", body)
        text = re.sub(r"<[^>]+>", " ", text)
        text = re.sub(r"\s+", " ", text).strip()
        digest = hashlib.sha256(text.encode()).hexdigest()
        prev = old.get("content_sha256")
        if prev is None:
            status, note = "ok", "baseline recorded"
        elif prev != digest:
            status, note = "changed", "public profile content changed since last run"
        else:
            status, note = "ok", "unchanged"
        data = {"check": "luma-profile", "ran_at": now.isoformat(timespec="seconds"),
                "status": status, "http_status": http_status,
                "content_sha256": digest, "content_note": note,
                "expected_interval_hours": 24,
                "note": "Public profile only. The signed-in registrations list is an agent-side check, deliberately not in CI."}
        code = 0
    except Exception as e:
        data = {"check": "luma-profile", "ran_at": now.isoformat(timespec="seconds"),
                "status": "failed", "error": type(e).__name__,
                "expected_interval_hours": 24}
        if old.get("content_sha256"):
            data["content_sha256"] = old["content_sha256"]
        code = 1
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(data, f, indent=2)
    sys.exit(code)


if __name__ == "__main__":
    main()
