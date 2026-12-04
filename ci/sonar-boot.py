#!/usr/bin/env python3
"""Așteaptă SonarQube, schimbă parola inițială și scrie tokenul în mediul jobului."""
import base64
import json
import os
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get("SONAR_URL", "http://127.0.0.1:9000")
ENV_FILE = os.environ.get("GITHUB_ENV", "")


def call(path, form=None, user="admin", password="admin"):
    data = None
    headers = {}
    if form is not None:
        data = urllib.parse.urlencode(form).encode()
        headers["Content-Type"] = "application/x-www-form-urlencoded"
    request = urllib.request.Request(BASE + path, data=data, headers=headers)
    token = base64.b64encode(f"{user}:{password}".encode()).decode()
    request.add_header("Authorization", "Basic " + token)
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.status, response.read().decode()
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode()


def wait_up():
    deadline = time.time() + 300
    while time.time() < deadline:
        try:
            status, body = call("/api/system/status")
        except Exception as error:
            print("astept pornirea:", error)
            time.sleep(5)
            continue
        print(body.strip()[:180])
        if status == 200 and '"status":"UP"' in body:
            return
        time.sleep(5)
    raise SystemExit("SonarQube nu a ajuns UP")


def main():
    wait_up()
    password = "Aa1!" + secrets.token_urlsafe(18)
    status, body = call(
        "/api/users/change_password",
        {"login": "admin", "previousPassword": "admin", "password": password},
    )
    if status not in (200, 204):
        raise SystemExit(f"parola inițială nu a putut fi schimbată ({status}) {body[:180]}")
    status, body = call(
        "/api/user_tokens/generate",
        {"name": "halovyn-" + str(int(time.time())), "type": "USER_TOKEN"},
        password=password,
    )
    if status not in (200, 201):
        raise SystemExit(f"tokenul nu a putut fi creat ({status}) {body[:180]}")
    token = json.loads(body)["token"]
    print(f"::add-mask::{token}")
    print(f"::add-mask::{password}")
    configure(password)
    if not ENV_FILE:
        raise SystemExit("GITHUB_ENV lipsește")
    with open(ENV_FILE, "a", encoding="utf-8") as handle:
        handle.write(f"SONAR_TOKEN={token}\n")
        handle.write(f"SONAR_HOST_URL={BASE}\n")
        handle.write(f"SONAR_ADMIN_PASSWORD={password}\n")
    print("Tokenul de analiză a fost creat.")


def admin(path, form, password):
    return call(path, form, user="admin", password=password)


def tune(password, profile_key):
    """Oprește mirosurile minore. Bug-urile și vulnerabilitățile rămân toate pornite."""
    stopped = 0
    page = 1
    while page <= 20:
        status, body = call(
            "/api/rules/search?languages=kotlin&types=CODE_SMELL"
            f"&severities=INFO,MINOR&activation=true&qprofile={urllib.parse.quote(profile_key)}"
            f"&ps=500&p={page}",
            user="admin",
            password=password,
        )
        if status != 200:
            print(f"căutare reguli: {status} {body[:160]}")
            return stopped
        rules = json.loads(body).get("rules") or []
        if not rules:
            break
        for rule in rules:
            if rule.get("severity") not in ("INFO", "MINOR"):
                continue
            tags = set(rule.get("tags") or [])
            if tags & {"security", "owasp", "cwe"}:
                continue
            key = rule.get("key")
            if not key:
                continue
            status, _body = admin(
                "/api/qualityprofiles/deactivate_rule",
                {"key": profile_key, "rule": key},
                password,
            )
            if status in (200, 204):
                stopped += 1
        if len(rules) < 500:
            break
        page += 1
    print(f"reguli de zgomot oprite: {stopped}")
    return stopped


def configure(password):
    status, body = admin(
        "/api/projects/create",
        {"project": "Halovyn", "name": "Halovyn"},
        password,
    )
    if status not in (200, 204) and "already exists" not in body:
        print(f"proiectul nu a putut fi creat ({status}) {body[:180]}")
    profiles = []
    deadline = time.time() + 90
    while time.time() < deadline:
        status, body = call(
            "/api/qualityprofiles/search?language=kotlin",
            user="admin",
            password=password,
        )
        if status == 200:
            profiles = json.loads(body).get("profiles") or []
            if profiles:
                break
        time.sleep(3)
    by_name = {item.get("name"): item for item in profiles}
    chosen = next(
        (name for name in ("Sonar way comprehensive", "Sonar way", "Sonar way core") if name in by_name),
        None,
    )
    if chosen:
        source_key = by_name[chosen].get("key")
        status, body = admin(
            "/api/qualityprofiles/copy",
            {"fromKey": source_key, "toName": "Halovyn"},
            password,
        )
        print(f"copie profil: {status} {body[:160]}")
        target = chosen
        if status in (200, 201):
            copied = json.loads(body)
            profile_key = copied.get("key") or (copied.get("profile") or {}).get("key")
            if profile_key:
                tune(password, profile_key)
                target = "Halovyn"
        status, body = admin(
            "/api/qualityprofiles/add_project",
            {"language": "kotlin", "project": "Halovyn", "qualityProfile": target},
            password,
        )
        print(f"profil Kotlin: {target} ({status})")
    else:
        print("niciun profil Kotlin nu este gata; rămâne profilul implicit")
    status, body = admin("/api/qualitygates/create", {"name": "Halovyn"}, password)
    if status not in (200, 204) and "already exists" not in body and "errors" not in body:
        print(f"pragul nu a putut fi creat ({status}) {body[:180]}")
    status, body = call("/api/qualitygates/show?name=Halovyn", user="admin", password=password)
    if status != 200:
        print(f"pragul Halovyn nu poate fi citit ({status})")
        return
    gate = json.loads(body)
    existing = {item.get("metric") for item in gate.get("conditions") or []}
    for metric in ("vulnerabilities", "new_vulnerabilities", "software_quality_security_issues"):
        if metric in existing:
            print(f"condiție {metric}: există deja")
            break
        status, body = admin(
            "/api/qualitygates/create_condition",
            {"gateName": "Halovyn", "metric": metric, "op": "GT", "error": "0"},
            password,
        )
        print(f"condiție {metric}: {status} {body[:120]}")
        if status in (200, 204):
            break
    status, body = admin(
        "/api/qualitygates/select",
        {"gateName": "Halovyn", "projectKey": "Halovyn"},
        password,
    )
    print(f"prag pe proiect: {status}")


if __name__ == "__main__":
    main()
