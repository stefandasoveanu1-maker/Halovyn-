#!/usr/bin/env python3
"""Așteaptă raportul și afișează bug-urile și vulnerabilitățile."""
import base64
import json
import os
import time
import urllib.error
import urllib.request

BASE = os.environ.get("SONAR_HOST_URL", "http://127.0.0.1:9000")
TOKEN = os.environ["SONAR_TOKEN"]
PROJECT = "Halovyn"


def call(path):
    request = urllib.request.Request(BASE + path)
    basic = base64.b64encode(f"{TOKEN}:".encode()).decode()
    request.add_header("Authorization", "Basic " + basic)
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        raise SystemExit(f"{path} a răspuns {error.code}: {error.read().decode()[:200]}")


def wait_report():
    deadline = time.time() + 180
    while time.time() < deadline:
        data = call(f"/api/ce/activity?component={PROJECT}&ps=1")
        tasks = data.get("tasks") or []
        if tasks:
            status = tasks[0].get("status")
            print("raport:", status)
            if status == "SUCCESS":
                return
            if status in ("FAILED", "CANCELED"):
                raise SystemExit("raportul SonarQube a eșuat")
        time.sleep(3)
    raise SystemExit("raportul SonarQube nu s-a terminat")


def main():
    wait_report()
    data = call(
        f"/api/issues/search?componentKeys={PROJECT}&resolved=false&ps=100&types=BUG,VULNERABILITY"
    )
    issues = data.get("issues") or []
    bugs = [item for item in issues if item.get("type") == "BUG"]
    vulns = [item for item in issues if item.get("type") == "VULNERABILITY"]
    lines = [
        f"SonarQube: {len(bugs)} bug-uri, {len(vulns)} vulnerabilități",
    ]
    for item in issues:
        lines.append(
            f"  {item.get('type')} {item.get('severity')} {item.get('component')}:{item.get('line')} {item.get('message')}"
        )
    text = "\n".join(lines)
    print(text)
    os.makedirs("ci", exist_ok=True)
    with open("ci/sonar-summary.txt", "w", encoding="utf-8") as handle:
        handle.write(text + "\n")
    if vulns:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
