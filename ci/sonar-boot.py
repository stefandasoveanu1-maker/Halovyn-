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
    if not ENV_FILE:
        raise SystemExit("GITHUB_ENV lipsește")
    with open(ENV_FILE, "a", encoding="utf-8") as handle:
        handle.write(f"SONAR_TOKEN={token}\n")
        handle.write(f"SONAR_HOST_URL={BASE}\n")
        handle.write(f"SONAR_ADMIN_PASSWORD={password}\n")
    print("Tokenul de analiză a fost creat.")


if __name__ == "__main__":
    main()
