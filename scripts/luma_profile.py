"""Manual check of the owner's public Luma profile for hosted-event changes.

This repo's luma-public check, moved in 2026-12-01; manual-only since
2026-12-10, because the daily cron asked lu.ma for a page that rarely changes.
Run it from the luma-profile workflow's Actions tab. Fetches the public page,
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
        m = re.search(r"(\d+) Hosted (\d+) Attended", text)
        counters = {"hosted": int(m.group(1)), "attended": int(m.group(2))} if m else None
        rest = re.sub(r"\d+ Hosted \d+ Attended", "", text)
        old_text = old.get("content_text")
        old_rest = re.sub(r"\d+ Hosted \d+ Attended", "", old_text) if old_text else None
        if prev is None:
            status, note = "ok", "baseline recorded"
        elif prev == digest:
            status, note = "ok", "unchanged"
        elif old_text is None:
            status, note = "changed", "public profile content changed since last run (no stored text to diff)"
        elif old_rest == rest:
            # only the Hosted/Attended counters moved: cosmetic, not a content change
            status, note = "ok", "counters only: %s -> %s" % (old.get("counters"), counters)
        else:
            status, note = "changed", "profile text changed beyond counters; see content_text and previous_text"
        data = {"check": "luma-profile", "ran_at": now.isoformat(timespec="seconds"),
                "status": status, "http_status": http_status,
                "content_sha256": digest, "content_note": note,
                "content_text": text, "counters": counters,
                "expected_interval_hours": None,
                "cadence": "manual (workflow_dispatch only)",
                "note": "Public profile only. The signed-in registrations list is an agent-side check, deliberately not in CI."}
        if status == "changed" and old_text:
            data["previous_text"] = old_text
        code = 0
    except Exception as e:
        data = {"check": "luma-profile", "ran_at": now.isoformat(timespec="seconds"),
                "status": "failed", "error": type(e).__name__,
                "expected_interval_hours": None,
                "cadence": "manual (workflow_dispatch only)"}
        if old.get("content_sha256"):
            data["content_sha256"] = old["content_sha256"]
        code = 1
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(data, f, indent=2)
    sys.exit(code)


if __name__ == "__main__":
    main()
