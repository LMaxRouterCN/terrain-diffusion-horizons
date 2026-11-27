#!/usr/bin/env python3
"""CI 专用: 按 stonecutter.properties.toml 声明下载 Distant Horizons 编译期 jar.

libs/ 被 gitignore (3 x ~28MB), CI 在构建前从 Modrinth 拉取 compileOnly 所需的 DH jar;
本地开发者自行把 jar 放进 libs/ (同名).

设计约定: toml 里的 deps.dh-jar 文件名必须与 Modrinth 上的文件名严格一致 —
命名漂移在这里显性失败, 而不是静默缺 jar 导致编译期 "package does not exist".
(DH 的双 loader jar 按 Modrinth 惯例 loader 字母序命名, 如 1.20.1 = fabric-forge)
"""

import json
import pathlib
import re
import sys
import tomllib
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
API = "https://api.modrinth.com/v2/project/distanthorizons/version"
UA = "tdh-ci/1.0 (github.com/LMaxRouterCN/terrain-diffusion-horizons)"


def wanted_jars() -> list[str]:
    data = tomllib.loads((ROOT / "stonecutter.properties.toml").read_text(encoding="utf-8"))
    jars: list[str] = []
    for loader in ("fabric", "forge", "neoforge"):
        for cfg in data.get(loader, {}).values():
            jar = cfg.get("deps", {}).get("dh-jar")
            if jar and jar not in jars:
                jars.append(jar)
    if not jars:
        sys.exit("no deps.dh-jar found in stonecutter.properties.toml")
    return jars


def parse(name: str) -> tuple[str, str]:
    # DistantHorizons-<dhver>-<mc>-<loaders...>.jar
    m = re.fullmatch(r"DistantHorizons-(\d+(?:\.\d+)*)-(\d+(?:\.\d+)*)-[\w-]+\.jar", name)
    if not m:
        sys.exit(f"unparseable dh-jar name: {name}")
    return m.group(1), m.group(2)


def main() -> None:
    jars = wanted_jars()
    req = urllib.request.Request(API, headers={"User-Agent": UA})
    versions = json.load(urllib.request.urlopen(req, timeout=60))

    for jar in jars:
        dhver, mc = parse(jar)
        entry = None
        for v in versions:
            # version_number 形态有 "3.3.3" 与 "3.3.3-1.20.1" 两种, 取首段比对 DH 版本
            if v.get("version_number", "").split("-")[0] != dhver:
                continue
            if mc not in v.get("game_versions", []):
                continue
            primary = [f for f in v.get("files", []) if f.get("primary")]
            if primary:
                entry = primary[0]
                break
        if entry is None:
            sys.exit(f"no Modrinth file for {jar} (dh={dhver} mc={mc})")
        if entry["filename"] != jar:
            sys.exit(f"naming drift: toml wants {jar}, Modrinth has {entry['filename']}")
        dest = ROOT / "libs" / jar
        dest.parent.mkdir(exist_ok=True)
        urllib.request.urlretrieve(entry["url"], dest)
        print(f"fetched {jar} ({entry['size']} bytes)")


if __name__ == "__main__":
    main()