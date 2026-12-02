#!/usr/bin/env python3
"""Audit the project's version catalog against Maven Central / Google Maven.

Prints the latest stable version for every dependency referenced by
gradle/libs.versions.toml. Run from the repository root:

    python3 tools/version-audit.py

Versions with alpha/beta/rc/snapshot/eap/M markers are ignored unless no
stable release exists. Update this file's artifact map when a new dependency
family is added to the catalog.
"""
import re, sys, urllib.request, concurrent.futures, xml.etree.ElementTree as ET

MAVEN = "https://repo1.maven.org/maven2/{path}/maven-metadata.xml"
GOOGLE = "https://dl.google.com/dl/android/maven2/{path}/maven-metadata.xml"

artifacts = {
 "kotlin": ("org.jetbrains.kotlin", "kotlin-gradle-plugin", "central"),
 "agp": ("com.android.tools.build", "gradle", "google"),
 "composeMP": ("org.jetbrains.compose", "compose-gradle-plugin", "central"),
 "material3": ("org.jetbrains.compose.material3", "material3", "central"),
 "material3Adaptive": ("org.jetbrains.compose.material3.adaptive", "adaptive", "central"),
 "materialIcons": ("org.jetbrains.compose.material", "material-icons-core", "central"),
 "uiBackhandler": ("org.jetbrains.compose.ui", "ui-backhandler", "central"),
 "lifecycle": ("org.jetbrains.androidx.lifecycle", "lifecycle-viewmodel", "central"),
 "navigationCompose": ("org.jetbrains.androidx.navigation", "navigation-compose", "central"),
 "activity": ("androidx.activity", "activity-compose", "google"),
 "appcompat": ("androidx.appcompat", "appcompat", "google"),
 "coreKtx": ("androidx.core", "core-ktx", "google"),
 "espresso": ("androidx.test.espresso", "espresso-core", "google"),
 "testExtJunit": ("androidx.test.ext", "junit", "google"),
 "constraintlayout": ("androidx.constraintlayout", "constraintlayout", "google"),
 "paging": ("androidx.paging", "paging-common", "google"),
 "room": ("androidx.room", "room-runtime", "google"),
 "sqlite": ("androidx.sqlite", "sqlite-bundled", "google"),
 "uiAndroid": ("androidx.compose.ui", "ui-android", "google"),
 "coroutines": ("org.jetbrains.kotlinx", "kotlinx-coroutines-core", "central"),
 "serialization": ("org.jetbrains.kotlinx", "kotlinx-serialization-json", "central"),
 "datetime": ("org.jetbrains.kotlinx", "kotlinx-datetime", "central"),
 "kodein": ("org.kodein.di", "kodein-di", "central"),
 "ktorfit": ("de.jensklingenberg.ktorfit", "ktorfit-lib", "central"),
 "ktor": ("io.ktor", "ktor-client-core", "central"),
 "voyager": ("cafe.adriel.voyager", "voyager-navigator", "central"),
 "ksp": ("com.google.devtools.ksp", "symbol-processing-gradle-plugin", "central"),
 "sqlDelight": ("app.cash.sqldelight", "gradle-plugin", "central"),
 "wire": ("com.squareup.wire", "wire-gradle-plugin", "central"),
 "sketch": ("io.github.panpf.sketch4", "sketch-compose", "central"),
 "zoomimage": ("io.github.panpf.zoomimage", "zoomimage-compose", "central"),
 "reorderable": ("sh.calvin.reorderable", "reorderable", "central"),
 "kmpalette": ("com.kmpalette", "kmpalette-core", "central"),
 "ksoup": ("com.fleeksoft.ksoup", "ksoup", "central"),
 "xmlutil": ("io.github.pdvrieze.xmlutil", "serialization", "central"),
 "webview": ("io.github.kevinnzou", "compose-webview-multiplatform", "central"),
 "coil3": ("io.coil-kt.coil3", "coil-compose", "central"),
 "junit": ("junit", "junit", "central"),
}

def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "thread-version-audit"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.read().decode("utf-8", "replace")

BAD = re.compile(r"(?i)(alpha|beta|rc|snapshot|dev|eap|preview|nightly|compat|M\d+$|B\d+$)")
def key(v):
    parts = re.split(r"[.\-_+]", v)
    out = []
    for p in parts:
        out.append((0, int(p)) if p.isdigit() else (1, p))
    return out

def best(versions):
    stable = [v for v in versions if not BAD.search(v)]
    return max(stable, key=key) if stable else None

def one(item):
    name, (g, a, repo) = item
    path = g.replace(".", "/") + "/" + a
    urls = [MAVEN.format(path=path)]
    if repo == "google":
        urls.insert(0, GOOGLE.format(path=path))
    for u in urls:
        try:
            xml = fetch(u)
            root = ET.fromstring(xml)
            vs = [e.text for e in root.findall(".//version") if e.text]
            return name, best(vs), (max(vs, key=key) if vs else None)
        except Exception:
            continue
    return name, "ERR", None

with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
    for name, b, latest_raw in ex.map(one, artifacts.items()):
        print(f"{name}\t{b}\t{latest_raw}")
