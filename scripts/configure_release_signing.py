"""Run on the signing machine with Python 3.9+, keytool and an authenticated GitHub CLI."""
import argparse
import base64
import getpass
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess

from publish_release import CERTIFICATE

REPO = "LuuSir/Pocket-Favorites"
ENVIRONMENT = "release"
PREFIX = "RESOURCETREE_SIGNING_"


def keytool():
    exe = "keytool.exe" if os.name == "nt" else "keytool"
    for home in (os.getenv("JAVA_HOME"), r"C:\Program Files\Android\Android Studio\jbr"):
        if home and (Path(home) / "bin" / exe).is_file():
            return str(Path(home) / "bin" / exe)
    if not shutil.which(exe):
        raise SystemExit("Install a JDK or set JAVA_HOME to the Android Studio jbr directory.")
    return exe


def select_store(path):
    if path:
        return Path(path).expanduser()
    root = Path.home() / ".android" / "pocket-favorites-release"
    candidates = [p for p in root.glob("*") if p.suffix.lower() in {".jks", ".p12", ".keystore", ".pfx"}]
    if len(candidates) == 1:
        return candidates[0]
    raise SystemExit("Pass --store with the original keystore path. No new key will be created.")


def verify_store(store, alias, password):
    result = subprocess.run(
        [keytool(), "-exportcert", "-keystore", str(store), "-alias", alias, "-storepass:env", "STORE_PASS"],
        env={**os.environ, "STORE_PASS": password}, stdin=subprocess.DEVNULL, capture_output=True)
    if result.returncode:
        raise SystemExit("Cannot read the certificate. Check the keystore, key alias and store password.")
    if hashlib.sha256(result.stdout).hexdigest() != CERTIFICATE:
        raise SystemExit("Certificate mismatch. Only the original 1.0.3 release key is accepted.")
    print("Verified certificate SHA-256", CERTIFICATE)


def gh(*args, data=None):
    # Pin the host and do not pass unrelated signing environment variables to gh.
    env = {k: v for k, v in os.environ.items() if not k.startswith(PREFIX) and k != "GH_DEBUG"}
    env["GH_HOST"] = "github.com"
    result = subprocess.run(["gh", *args], input=data, env=env, capture_output=True)
    if result.returncode:
        raise SystemExit(f"gh {args[0]} failed. Check gh auth status and repository admin access.")
    return result.stdout


def prepare_environment():
    api = f"repos/{REPO}/environments"
    page = json.loads(gh("api", api + "?per_page=100"))
    current = next((env for env in page["environments"] if env["name"].lower() == ENVIRONMENT), None)
    endpoint = f"{api}/{ENVIRONMENT}"
    if current is None:
        if page["total_count"] > len(page["environments"]):
            raise SystemExit("Configure the release environment manually, then retry.")
        gh("api", "-X", "PUT", endpoint, "-F", "deployment_branch_policy[protected_branches]=false",
           "-F", "deployment_branch_policy[custom_branch_policies]=true")
        gh("api", "-X", "POST", endpoint + "/deployment-branch-policies", "-f", "name=main", "-f", "type=branch")
    policy = json.loads(gh("api", endpoint)).get("deployment_branch_policy") or {}
    if not policy.get("custom_branch_policies"):
        raise SystemExit("In Settings > Environments > release, allow only the main branch, then retry.")
    policies = json.loads(gh("api", endpoint + "/deployment-branch-policies"))
    rules = [(p["name"], p["type"]) for p in policies["branch_policies"]]
    if policies["total_count"] != 1 or rules != [("main", "branch")]:
        raise SystemExit("The release environment must allow only the main branch. Existing settings were preserved.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--store", default=os.getenv(PREFIX + "STORE"))
    parser.add_argument("--alias", default=os.getenv(PREFIX + "ALIAS"))
    parser.add_argument("--check-only", action="store_true", help="Verify the public certificate offline and exit.")
    args = parser.parse_args()
    store = select_store(args.store)
    if not store.is_file() or store.stat().st_size > 36 * 1024:
        raise SystemExit("The store must exist and fit the GitHub 48 KiB secret limit after Base64 encoding.")
    alias = args.alias or input("Existing release key alias: ").strip()
    password = os.getenv(PREFIX + "STORE_PASSWORD") or getpass.getpass("Keystore password: ")
    verify_store(store, alias, password)
    if args.check_only:
        return
    if not shutil.which("gh"):
        raise SystemExit("Install GitHub CLI and run gh auth login first.")
    key_password = os.getenv(PREFIX + "KEY_PASSWORD") or getpass.getpass("Key password (Enter if same): ") or password
    print(f"Destination: github.com/{REPO} > Environments > {ENVIRONMENT}")
    print("This creates a main-only environment if missing and sets or replaces its four signing secrets.")
    if input("Type release to continue: ").strip() != ENVIRONMENT:
        raise SystemExit("Cancelled. Nothing was uploaded.")
    prepare_environment()
    values = {
        "STORE_BASE64": base64.b64encode(store.read_bytes()),
        "STORE_PASSWORD": password.encode("utf-8"),
        "ALIAS": alias.encode("utf-8"),
        "KEY_PASSWORD": key_password.encode("utf-8"),
    }
    for name, value in values.items():
        gh("secret", "set", PREFIX + name, "--env", ENVIRONMENT, "--repo", "github.com/" + REPO, data=value)
        print("Configured", PREFIX + name)
    print("Ready for Actions > Android Release > Run workflow on main.")


if __name__ == "__main__":
    main()
