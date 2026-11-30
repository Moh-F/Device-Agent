#!/usr/bin/env python3
"""Turns a fresh copy of App-Template into a new app. Run once, from the repo root.

python3 scripts/init_app.py --name "My App" --name-ar "تطبيقي" --package com.mohdev.myapp --repo Moh-F/My-App [--name-de "Meine App"]
"""
import argparse, os, re, shutil, sys

OLD_PKG = "com.mohdev.appname"
OLD_NAME = "App Template"
OLD_REPO_NAME = "App-Template"
TEXT_EXT = {".kt", ".kts", ".xml", ".md", ".yml", ".yaml", ".properties", ".json", ".html", ".txt", ".pro"}
SKIP_DIRS = {".git", "build", ".gradle", ".idea"}

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--name", required=True, help="display name, e.g. 'My App'")
    ap.add_argument("--name-ar", help="Arabic display name (default: same as --name)")
    ap.add_argument("--name-de", help="German display name (default: same as --name)")
    ap.add_argument("--package", required=True, help="new package / applicationId, e.g. com.mohdev.myapp")
    ap.add_argument("--repo", required=True, help="Owner/Name on GitHub, e.g. Moh-F/My-App")
    a = ap.parse_args()

    if os.path.exists(".initialized"):
        sys.exit("Already initialized (.initialized exists). Nothing done.")
    if not os.path.isdir("app/src/main/java/com/mohdev/appname"):
        sys.exit("Run this from the repo root of an untouched App-Template copy.")
    if not re.fullmatch(r"[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*){2,}", a.package):
        sys.exit("Invalid package. Use lowercase like com.mohdev.myapp")
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", a.repo):
        sys.exit("Invalid --repo. Use Owner/Name")
    if "<" in a.name + (a.name_ar or "") + (a.name_de or "") or "&" in a.name:
        sys.exit("Names must not contain < or &")
    owner, repo_name = a.repo.split("/")

    # 1) move source directories
    for base in ("app/src/main/java", "app/src/test/java"):
        old = os.path.join(base, *OLD_PKG.split("."))
        if os.path.isdir(old):
            new = os.path.join(base, *a.package.split("."))
            os.makedirs(os.path.dirname(new), exist_ok=True)
            shutil.move(old, new)
            # remove empty leftover parents of the old path
            p = os.path.dirname(old)
            while p != base and os.path.isdir(p) and not os.listdir(p):
                os.rmdir(p); p = os.path.dirname(p)

    # 2) text replacements
    for root, dirs, files in os.walk("."):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for f in files:
            path = os.path.join(root, f)
            if os.path.splitext(f)[1] not in TEXT_EXT and f not in ("LICENSE", "CODEOWNERS"):
                continue
            if path.endswith("init_app.py") or "/.claude/" in path.replace("\\", "/"):
                continue
            try:
                s = open(path, encoding="utf-8").read()
            except UnicodeDecodeError:
                continue
            t = s.replace(OLD_PKG, a.package).replace(OLD_REPO_NAME, repo_name).replace(OLD_NAME, a.name)
            t = t.replace("Moh-F/" + repo_name, a.repo) if owner != "Moh-F" else t
            if t != s:
                open(path, "w", encoding="utf-8", newline="").write(t)

    # 3) per-language app names
    for lang, val in (("", a.name), ("-ar", a.name_ar or a.name), ("-de", a.name_de or a.name)):
        p = f"app/src/main/res/values{lang}/strings.xml"
        s = open(p, encoding="utf-8").read()
        s = re.sub(r'(<string name="app_name">).*?(</string>)', lambda m: m.group(1) + val + m.group(2), s)
        open(p, "w", encoding="utf-8").write(s)

    # 4) gradle.properties
    s = open("gradle.properties", encoding="utf-8").read()
    s = re.sub(r"^GITHUB_OWNER=.*$", f"GITHUB_OWNER={owner}", s, flags=re.M)
    s = re.sub(r"^GITHUB_REPO=.*$", f"GITHUB_REPO={repo_name}", s, flags=re.M)
    open("gradle.properties", "w", encoding="utf-8").write(s)

    open(".initialized", "w").write(f"{a.package} {a.repo}\n")
    print(f"Done: {a.name} | {a.package} | {a.repo}")
    print("Next: replace the icon (res/drawable), edit Schema.fields + MainScreen, then follow docs/NEW-APP-CHECKLIST.md")

if __name__ == "__main__":
    main()
