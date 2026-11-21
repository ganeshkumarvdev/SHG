"""Create private local-only Docker secrets and a short-lived localhost certificate."""
import argparse
import os
from pathlib import Path
import secrets
import shutil
import subprocess


def prepare(directory: Path) -> None:
    directory.mkdir(parents=True, exist_ok=True, mode=0o700)
    os.chmod(directory, 0o700)
    for name in ("postgres_password", "migrator_password", "runtime_password", "bootstrap_password"):
        path = directory / name
        if not path.exists():
            # The parent is private on the host. File readability is required by
            # non-root containers; Compose file secrets cannot remap uid/mode.
            with path.open("x", encoding="ascii") as output:
                output.write(secrets.token_hex(24))
            os.chmod(path, 0o444)
    cert, key = directory / "tls.crt", directory / "tls.key"
    if cert.exists() != key.exists():
        raise RuntimeError("Both TLS files must exist together; existing files are never overwritten")
    if not cert.exists():
        openssl = shutil.which("openssl")
        if not openssl:
            raise RuntimeError("OpenSSL is required to generate the local-only certificate")
        config = directory / "openssl.cnf"
        config.write_text("[req]\ndistinguished_name=dn\n[dn]\n", encoding="ascii")
        subprocess.run([openssl, "req", "-config", str(config), "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2",
                        "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost",
                        "-keyout", str(key), "-out", str(cert)], check=True, capture_output=True)
        os.chmod(cert, 0o444)
        os.chmod(key, 0o444)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, default=Path(os.environ.get("SHG_LOCAL_DIR", ".local")))
    args = parser.parse_args()
    prepare(args.directory.resolve())
    print("Local secret files and localhost certificate prepared; no values printed.")
