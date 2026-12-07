#!/usr/bin/env python3
"""Печатает id доступного симулятора iPhone с самой новой iOS (для автопроверки на GitHub)."""
import json, re, subprocess, sys

data = json.loads(subprocess.check_output(["xcrun", "simctl", "list", "devices", "available", "--json"]))
best = None
for runtime, devices in data.get("devices", {}).items():
    m = re.search(r"iOS-(\d+)-(\d+)", runtime)
    if not m:
        continue
    ver = (int(m.group(1)), int(m.group(2)))
    for d in devices:
        if d.get("isAvailable") and d.get("name", "").startswith("iPhone"):
            if best is None or ver > best[0]:
                best = (ver, d["udid"], d["name"])
if not best:
    sys.exit("нет доступного симулятора iPhone")
print(best[1])
print(f"симулятор: {best[2]}, iOS {best[0][0]}.{best[0][1]}", file=sys.stderr)
