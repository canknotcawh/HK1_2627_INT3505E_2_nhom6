#!/usr/bin/python3 -I
"""Forced SSH command. No shell commands or client-selected paths."""
import hashlib
import os
import re
import signal
import socket
import sys

import jwt

ISSUER = "https://token.actions.githubusercontent.com"
REPO = "canknotcawh/HK1_2627_INT3505E_2_nhom6"
LIMIT = 32 * 1024 * 1024


def authorize(token, sha, archive):
    key = jwt.PyJWKClient(ISSUER + "/.well-known/jwks").get_signing_key_from_jwt(token)
    claims = jwt.decode(token, key.key, algorithms=["RS256"], issuer=ISSUER,
                        audience="lms-staging-" + hashlib.sha256(archive).hexdigest(),
                        options={"require": ["exp", "iat", "nbf", "jti"]})
    expected = {
        "repository_id": "1362331903",
        "repository": REPO,
        "ref": "refs/heads/main",
        "event_name": "push",
        "environment": "staging",
        "workflow_ref": REPO + "/.github/workflows/ci-cd.yml@refs/heads/main",
        "sha": sha,
    }
    if any(claims.get(k) != v for k, v in expected.items()):
        raise ValueError("Wrong deployment identity")
    return hashlib.sha256(claims["jti"].encode()).hexdigest()


def main():
    signal.alarm(120)
    command = re.fullmatch(r"deploy ([0-9a-f]{40})", os.getenv("SSH_ORIGINAL_COMMAND", ""))
    if not command:
        raise ValueError("Invalid command")
    sha = command[1]
    token = sys.stdin.buffer.readline(16384)
    if not token.endswith(b"\n") or token == b"\n":
        raise ValueError("Missing token")
    archive = sys.stdin.buffer.read(LIMIT + 1)
    if not 0 < len(archive) <= LIMIT:
        raise ValueError("Invalid upload size")
    nonce = authorize(token.strip().decode("ascii"), sha, archive)
    signal.alarm(0)
    with socket.socket(socket.AF_UNIX) as client:
        client.settimeout(2900)
        client.connect("/run/lms-staging.sock")
        client.sendall(f"{sha} {nonce}\n".encode() + archive)
        client.shutdown(socket.SHUT_WR)
        if client.makefile("rb").readline(128) != b"OK\n":
            raise RuntimeError("Deploy failed")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        sys.exit("Staging request denied or deployment failed.")
