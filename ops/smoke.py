"""Exercise a disposable HTTPS Compose stack; never use an existing project/database."""
import hashlib
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import shutil
import ssl
import subprocess
import time
import urllib.error
import urllib.request
from prepare_local import prepare

ROOT = Path(__file__).resolve().parents[1]


def main() -> None:
    identifier = "smoke-" + secrets.token_hex(5)
    project = "shg-" + identifier
    directory = ROOT / ".local" / identifier
    environment = dict(os.environ, SHG_LOCAL_DIR=directory.as_posix(), SHG_HTTPS_PORT="0",
                       SHG_IMAGE_TAG=identifier, SHG_BOOTSTRAP_LOGIN="smoke-admin")
    command = ["docker", "compose", "--project-name", project, "-f", str(ROOT / "compose.yml")]

    def compose(*arguments, check=True):
        result = subprocess.run(command + list(arguments), cwd=ROOT, env=environment,
                                text=True, capture_output=True, timeout=420)
        if check and result.returncode:
            # Avoid dumping config or secret-bearing process output.
            raise RuntimeError("Compose command failed: " + " ".join(arguments[:2]) + "\n" + result.stderr[-1800:])
        return result

    def sql(statement):
        return compose("exec", "-T", "db", "psql", "-U", "postgres", "-d", "shg", "-At", "-c", statement).stdout.strip()

    try:
        prepare(directory)
        compose("config", "--quiet")
        compose("build", "backend")
        compose("up", "--no-build", "-d", "nginx")
        bound = compose("port", "nginx", "8443").stdout.strip()
        port = int(bound.rsplit(":", 1)[1])
        if port == 0:
            raise RuntimeError("Docker did not allocate a published HTTPS port: " + bound)
        context = ssl.create_default_context(cafile=str(directory / "tls.crt"))
        jar = http.cookiejar.CookieJar()
        browser = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=context), urllib.request.HTTPCookieProcessor(jar))
        base = f"https://localhost:{port}"

        def request(path, method="GET", payload=None, headers=None, expected=200):
            data = None if payload is None else json.dumps(payload).encode()
            request_headers = {"Content-Type": "application/json", **(headers or {})}
            request = urllib.request.Request(base + path, data=data, headers=request_headers, method=method)
            try:
                response = browser.open(request, timeout=15)
            except urllib.error.HTTPError as error:
                response = error
            with response:
                body = response.read()
                if response.status != expected:
                    raise AssertionError(f"{method} {path}: expected {expected}, received {response.status}")
                return json.loads(body) if body and response.headers.get_content_type() == "application/json" else body, response.headers

        deadline = time.monotonic() + 30
        while True:
            try:
                csrf, headers = request("/api/v1/auth/csrf")
                break
            except (OSError, AssertionError):
                if time.monotonic() >= deadline:
                    raise
                time.sleep(1)
        cookie = headers.get("Set-Cookie", "")
        for flag in ("__Host-SHGSESSION=", "Secure", "HttpOnly", "Path=/", "SameSite=Lax"):
            if flag.lower() not in cookie.lower():
                raise AssertionError("Secure session cookie contract is missing " + flag)
        initial_cookie = next(value.value for value in jar if value.name == "__Host-SHGSESSION")
        request("/api/v1/loans", expected=401)
        request("/api/v1/auth/csrf", headers={"Host": "attacker.invalid"}, expected=421)
        request("/actuator/health", expected=404)
        request("/v3/api-docs", expected=404)
        request("/api/v1/auth/login", "POST", {"login": "smoke-admin", "password": "invalid"}, expected=403)
        if sql("SELECT count(*) FROM users") != "0":
            raise AssertionError("Normal migration/startup unexpectedly created a login account")
        compose("run", "--rm", "--no-deps", "bootstrap")
        password = (directory / "bootstrap_password").read_text(encoding="ascii")
        request("/api/v1/auth/login", "POST", {"login": "smoke-admin", "password": password},
                {"X-CSRF-TOKEN": csrf["token"], "Forwarded": "for=203.0.113.1;proto=http",
                 "X-Forwarded-For": "203.0.113.1", "X-Forwarded-Proto": "http"})
        if initial_cookie == next(value.value for value in jar if value.name == "__Host-SHGSESSION"):
            raise AssertionError("Login did not rotate the session")
        _, headers = request("/api/v1/auth/me")
        if "Strict-Transport-Security" not in headers:
            raise AssertionError("The backend did not recognize HTTPS from its trusted proxy")
        request("/api/v1/users", expected=403)
        request("/api/v1/auth/password-changes", "POST", {"currentPassword": password, "newPassword": "Smoke-Changed-Password-2026"},
                {"X-CSRF-TOKEN": csrf["token"]}, expected=403)
        csrf, _ = request("/api/v1/auth/csrf")
        request("/api/v1/auth/password-changes", "POST", {"currentPassword": password, "newPassword": "Smoke-Changed-Password-2026"},
                {"X-CSRF-TOKEN": csrf["token"]}, expected=204)
        csrf, _ = request("/api/v1/auth/csrf")
        request("/api/v1/auth/login", "POST", {"login": "smoke-admin", "password": "Smoke-Changed-Password-2026"}, {"X-CSRF-TOKEN": csrf["token"]})
        request("/api/v1/users")
        request("/api/v1/loans")  # Empty, because bootstrap grants no loan permissions.
        # Spoofed XFF was overwritten: only the actual proxy-observed address bucket exists.
        spoof_hash = hashlib.sha256(b"address:203.0.113.1").hexdigest()
        if sql("SELECT count(*) FROM login_rate_buckets WHERE key_hash = '" + spoof_hash + "'") != "0":
            raise AssertionError("Nginx accepted a forged client address")
        if sql("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL") != "4":
            raise AssertionError("Migration level differs from the reviewed V1-V4 chain")
        if sql("SELECT has_table_privilege('shg_app','public.flyway_schema_history','UPDATE')") != "f":
            raise AssertionError("Runtime can edit migration history")
        if sql("SELECT has_schema_privilege('shg_app','public','CREATE')") != "f":
            raise AssertionError("Runtime has schema DDL access")
        if sql("SELECT rolsuper OR rolcreatedb OR rolcreaterole FROM pg_roles WHERE rolname='shg_app'") != "f":
            raise AssertionError("Runtime role has administrative privileges")
        for service in ("db", "backend"):
            identity = compose("ps", "-q", service).stdout.strip()
            inspected = subprocess.run(["docker", "inspect", identity], capture_output=True, text=True, check=True)
            container = json.loads(inspected.stdout)[0]
            if container["HostConfig"].get("PortBindings"):
                raise AssertionError(service + " publishes a private port")
            if service == "backend":
                if container["Config"]["User"] != "10001:10001" or not container["HostConfig"]["ReadonlyRootfs"]:
                    raise AssertionError("Backend is not running non-root with a read-only filesystem")
                if any(value.startswith("SHG_DB_PASSWORD=") or value.startswith("SPRING_DATASOURCE_PASSWORD=")
                       for value in container["Config"].get("Env", [])):
                    raise AssertionError("Backend database password was supplied as environment text")
        # Readiness must actually depend on PostgreSQL, not only an open HTTP socket.
        compose("stop", "db")
        probe = compose("exec", "-T", "backend", "java", "-cp", "/opt/shg/probe", "org.shg.bootstrap.ContainerHealthProbe", check=False)
        if probe.returncode == 0:
            raise AssertionError("Readiness stayed healthy after stopping PostgreSQL")
        print("HTTPS Compose smoke passed: migration/runtime isolation, TLS, cookies, CSRF, sessions, proxy headers and DB readiness.")
    except Exception:
        # Bootstrap and SQL output are deliberately excluded. Application startup
        # logs contain no configured credential values in this synthetic stack.
        print(compose("logs", "--no-color", "--tail", "35", "migrate", "backend", "nginx", check=False).stdout)
        raise
    finally:
        cleanup = compose("down", "--volumes", "--remove-orphans", check=False)
        if cleanup.returncode:
            print("Cleanup failed for isolated project " + project + "; run docker compose --project-name " + project + " down --volumes manually.")
        subprocess.run(["docker", "image", "rm", "shg-backend:" + identifier], capture_output=True, check=False)
        # Only remove the exact temporary directory this invocation created.
        if directory.resolve().parent == (ROOT / ".local").resolve() and directory.name == identifier and directory.exists():
            for item in directory.iterdir():
                if item.is_file():
                    os.chmod(item, 0o600)
            shutil.rmtree(directory)


if __name__ == "__main__":
    main()
