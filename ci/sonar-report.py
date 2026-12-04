#!/usr/bin/env python3
"""Așteaptă raportul, scrie alertele și oprește jobul la vulnerabilități."""
import base64
import json
import os
import time
import urllib.error
import urllib.request

BASE = os.environ.get("SONAR_HOST_URL", "http://127.0.0.1:9000")
TOKEN = os.environ["SONAR_TOKEN"]
PROJECT = os.environ.get("SONAR_PROJECT", "Halovyn")
TITLE = "SonarQube: alerte deschise"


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


def place(item):
    component = item.get("component") or ""
    path = component.split(":", 1)[1] if ":" in component else component
    line = item.get("line") or 1
    message = (item.get("message") or "").replace("\n", " ").replace("%", "%25")
    kind = "warning"
    if item.get("type") == "VULNERABILITY" or item.get("severity") in ("BLOCKER", "CRITICAL"):
        kind = "error"
    print(f"::{kind} file={path},line={line}::{item.get('type')} {message}")


def github(method, path, payload=None):
    token = os.environ.get("GITHUB_TOKEN", "")
    repo = os.environ.get("GITHUB_REPOSITORY", "")
    if not token or not repo:
        return None
    data = None if payload is None else json.dumps(payload).encode()
    request = urllib.request.Request(
        f"https://api.github.com/repos/{repo}{path}",
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "Content-Type": "application/json",
            "User-Agent": "halovyn-sonar",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            raw = response.read().decode()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as error:
        print(f"alerta GitHub {method} {path}: {error.code} {error.read().decode()[:180]}")
        return None


def alert(text, issues):
    if os.environ.get("SONAR_ALERT", "true") != "true":
        return
    found = github("GET", "/issues?state=open&labels=sonar") or []
    current = next((item for item in found if item.get("title") == TITLE), None)
    if not issues:
        if current:
            github("PATCH", f"/issues/{current['number']}", {"state": "closed"})
            print("Alerta SonarQube a fost închisă.")
        else:
            print("Nicio alertă deschisă.")
        return
    body = text + "\n\nJobul se oprește dacă există o vulnerabilitate."
    if current:
        github("PATCH", f"/issues/{current['number']}", {"body": body})
        print(f"Alerta #{current['number']} a fost actualizată.")
        return
    created = github("POST", "/issues", {"title": TITLE, "body": body, "labels": ["sonar"]})
    if created and created.get("number"):
        print(f"Alerta #{created['number']} a fost deschisă.")


def main():
    wait_report()
    gate = call("/api/qualitygates/project_status?projectKey=Halovyn")
    gate_status = ((gate.get("projectStatus") or {}).get("status")) or "NONE"
    print(f"prag: {gate_status}")
    data = call(
        f"/api/issues/search?componentKeys={PROJECT}&resolved=false&ps=100&types=BUG,VULNERABILITY"
    )
    issues = data.get("issues") or []
    bugs = [item for item in issues if item.get("type") == "BUG"]
    vulns = [item for item in issues if item.get("type") == "VULNERABILITY"]
    smells = call(
        f"/api/issues/search?componentKeys={PROJECT}&resolved=false&ps=1&types=CODE_SMELL"
    )
    smell_count = smells.get("total") or 0
    lines = [
        f"SonarQube: prag {gate_status}, {len(bugs)} bug-uri, {len(vulns)} vulnerabilități, {smell_count} mirosuri"
    ]
    for item in issues:
        lines.append(
            f"  {item.get('type')} {item.get('severity')} {item.get('component')}:{item.get('line')} {item.get('message')}"
        )
        place(item)
    if not issues:
        print(f"::notice::SonarQube: prag {gate_status}, 0 bug-uri, 0 vulnerabilități")
    text = "\n".join(lines)
    print(text)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as handle:
            handle.write("## SonarQube\n\n```\n" + text + "\n```\n")
    os.makedirs("ci", exist_ok=True)
    with open("ci/sonar-summary.txt", "w", encoding="utf-8") as handle:
        handle.write(text + "\n")
    alert(text, issues)
    if vulns:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
