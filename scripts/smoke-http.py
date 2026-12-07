"""Read-only HTTP smoke check against the running app; password comes from APP_PASSWORD.

Only session login/logout and deliberately rejected writes are performed. No business data is inserted.
"""
import http.cookiejar
import json
import os
import urllib.error
import urllib.parse
import urllib.request


def main():
    base = os.getenv("APP_URL", "http://127.0.0.1:9132").rstrip("/")
    client = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

    def request(path, method="GET", data=None, headers=None, status=200):
        req = urllib.request.Request(base + path, data=data, headers=headers or {}, method=method)
        try:
            with client.open(req, timeout=20) as response:
                actual, body = response.status, response.read()
        except urllib.error.HTTPError as error:
            actual, body = error.code, error.read()
        assert actual == status, f"{method} {path}: expected {status}, got {actual}"
        return body

    request("/api/equipment", status=401)
    csrf = json.loads(request("/api/auth/csrf"))
    form = urllib.parse.urlencode({"username": os.getenv("APP_USER", "LinXiudeng"), "password": os.environ["APP_PASSWORD"]}).encode()
    request("/api/auth/login", "POST", form, {csrf["headerName"]: csrf["token"], "Content-Type": "application/x-www-form-urlencoded"}, 204)
    csrf = json.loads(request("/api/auth/csrf"))
    current = json.loads(request("/api/auth/me"))
    assert current["id"] == os.getenv("APP_USER", "LinXiudeng")
    catalog = json.loads(request("/api/catalog"))
    dashboard = json.loads(request("/api/dashboard"))
    assert len(catalog["warehouses"]) == 4 and len(catalog["categories"]) == 43
    assert request("/api/equipment/template").startswith(b"PK")
    for path in ["/", "/login", "/equipment", "/loans/1"]:
        assert b'<div id="app">' in request(path), f"SPA route failed: {path}"
    request("/api/profile", "PUT", b'{"name":"must-not-save"}', {"Content-Type": "application/json"}, 403)
    request("/api/profile", "PUT", b'{"name":"must-not-save","role":"SUPER_ADMIN"}',
            {"Content-Type": "application/json", csrf["headerName"]: csrf["token"]}, 400)
    assert json.loads(request("/api/auth/me"))["name"] == current["name"]
    request("/api/auth/logout", "POST", b"", {csrf["headerName"]: csrf["token"]}, 204)
    request("/api/auth/me", status=401)
    print(json.dumps({"httpSmoke": "passed", "warehouses": len(catalog["warehouses"]), "categories": len(catalog["categories"]), "dashboard": dashboard}, ensure_ascii=False))


if __name__ == "__main__":
    main()
