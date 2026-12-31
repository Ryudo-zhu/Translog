#!/usr/bin/env python3
"""Build Translog's offline English -> Indonesian dictionary.

Sources (both derived from Wiktionary, CC BY-SA / GFDL):
  1. Wiktextract data from kaikki.org: English entries with Indonesian translation tables.
  2. FreeDict eng-ind (WikDict), as a second opinion and to fill gaps.

Output: app/src/main/assets/web/dict-en-id.tsv
  one line per headword:  word <TAB> pos[,pos] <TAB> meaning1|meaning2|...
Meanings keep Wiktionary's sense order, so the first one is usually the most common.

Run in GitHub Actions (the dict workflow); it needs internet access.
"""
import gzip
import io
import json
import re
import sys
import tarfile
import urllib.request
import xml.etree.ElementTree as ET
from collections import OrderedDict

OUT = "app/src/main/assets/web/dict-en-id.tsv"
UA = {"User-Agent": "Translog-dict-builder (github.com/Ryudo-zhu/Translog)"}
KAIKKI_URLS = [
    "https://kaikki.org/dictionary/English/kaikki.org-dictionary-English.jsonl.gz",
    "https://kaikki.org/dictionary/English/kaikki.org-dictionary-English.jsonl",
]
MAX_MEANINGS = 6

entries = OrderedDict()  # key: lowercase word -> {"word", "pos": [], "m": []}


def add(word, pos, meaning):
    word = word.strip()
    meaning = re.sub(r"\s+", " ", meaning.strip())
    if not word or not meaning or "\t" in word or len(word) > 60 or len(meaning) > 60:
        return
    if "|" in meaning:
        return
    e = entries.setdefault(word.lower(), {"word": word, "pos": [], "m": []})
    if pos and pos not in e["pos"]:
        e["pos"].append(pos)
    if meaning.lower() not in (x.lower() for x in e["m"]):
        e["m"].append(meaning)


def open_url(url):
    req = urllib.request.Request(url, headers=UA)
    return urllib.request.urlopen(req, timeout=120)


def kaikki():
    for url in KAIKKI_URLS:
        try:
            resp = open_url(url)
        except Exception as e:  # noqa: BLE001
            print(f"kaikki: {url} failed: {e}")
            continue
        print(f"kaikki: reading {url}")
        stream = gzip.GzipFile(fileobj=resp) if url.endswith(".gz") else resp
        text = io.TextIOWrapper(stream, encoding="utf-8")
        n_lines = n_hits = 0
        for line in text:
            n_lines += 1
            try:
                d = json.loads(line)
            except ValueError:
                continue
            if d.get("lang_code", "en") != "en" and d.get("lang") not in (None, "English"):
                continue
            word, pos = d.get("word", ""), d.get("pos", "")
            trans = list(d.get("translations") or [])
            for s in d.get("senses") or []:
                trans.extend(s.get("translations") or [])
            hit = False
            for t in trans:
                code = t.get("lang_code") or t.get("code")
                if code == "id" or t.get("lang") == "Indonesian":
                    w = t.get("word") or ""
                    for part in re.split(r"[;,]", w):
                        add(word, pos, part)
                        hit = True
            n_hits += hit
            if n_lines % 200000 == 0:
                print(f"kaikki: {n_lines} lines, {n_hits} with Indonesian")
        print(f"kaikki: done, {n_lines} lines, {n_hits} entries with Indonesian")
        return True
    # Show what the folder offers, to fix the URL if kaikki renamed the file.
    try:
        html = open_url("https://kaikki.org/dictionary/English/index.html").read().decode("utf-8", "replace")
        print("kaikki links:", sorted(set(re.findall(r'href="([^"]+\.json[^"]*)"', html)))[:20])
    except Exception as e:  # noqa: BLE001
        print("kaikki index failed:", e)
    return False


SKIP_TAGS = {"obsolete", "archaic", "dialectal", "rare", "dated", "historical"}


def indonesian_inverted():
    """Indonesian Wiktionary entries with short English glosses, inverted (gloss -> Indonesian word).
    Added after the other sources, so they only append extra meanings or fill missing words."""
    url = "https://kaikki.org/dictionary/Indonesian/kaikki.org-dictionary-Indonesian.jsonl.gz"
    try:
        resp = open_url(url)
    except Exception as e:  # noqa: BLE001
        print("indonesian: failed:", e)
        return False
    text = io.TextIOWrapper(gzip.GzipFile(fileobj=resp), encoding="utf-8")
    n = 0
    before = len(entries)
    for line in text:
        try:
            d = json.loads(line)
        except ValueError:
            continue
        word, pos = d.get("word", ""), d.get("pos", "")
        if not word or word[0].isupper() or pos in ("name", "character", "symbol", "suffix", "prefix", "affix"):
            continue
        for s in d.get("senses") or []:
            if s.get("form_of") or s.get("alt_of") or SKIP_TAGS & set(s.get("tags") or []):
                continue
            for g in s.get("glosses") or []:
                g = re.sub(r"\([^)]*\)", "", g).strip()
                for piece in re.split(r"[;,]", g):
                    piece = piece.strip().lower()
                    piece = re.sub(r"^(to|a|an|the) ", "", piece)
                    if re.fullmatch(r"[a-z][a-z' -]{0,30}", piece) and len(piece.split()) <= 3:
                        add(piece, pos, word)
                        n += 1
    print(f"indonesian: {n} inverted pairs, {len(entries) - before} new English headwords")
    return True


def freedict():
    try:
        db = json.load(open_url("https://freedict.org/freedict-database.json"))
    except Exception as e:  # noqa: BLE001
        print("freedict: database failed:", e)
        return False
    item = next((d for d in db if d.get("name") == "eng-ind"), None)
    if not item:
        print("freedict: eng-ind not listed")
        return False
    rel = next((r for r in item.get("releases", []) if r.get("platform") == "src"), None)
    if not rel:
        print("freedict: no src release", [r.get("platform") for r in item.get("releases", [])])
        return False
    print("freedict:", rel.get("URL"), rel.get("version"))
    data = open_url(rel["URL"]).read()
    ns = "{http://www.tei-c.org/ns/1.0}"
    n = 0
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:*") as tar:
        for m in tar.getmembers():
            if not m.name.endswith(".tei"):
                continue
            for _, el in ET.iterparse(tar.extractfile(m)):
                if el.tag != ns + "entry":
                    continue
                orth = el.find(f"{ns}form/{ns}orth")
                pos_el = el.find(f".//{ns}gramGrp/{ns}pos")
                pos = (pos_el.text or "").strip() if pos_el is not None else ""
                if orth is None or not orth.text:
                    el.clear()
                    continue
                for q in el.iter(ns + "quote"):
                    if q.text:
                        add(orth.text, pos, q.text)
                n += 1
                el.clear()
    print(f"freedict: {n} entries")
    return True


STOP = {"si", "sang", "kah", "lah", "pun", "nya", "dah", "tah", "kan"}


def clean(meanings):
    """Drop particles and, when better options exist, words Indonesian text almost never uses
    (wordfreq zipf 0: archaic, regional or noisy inverted glosses)."""
    try:
        from wordfreq import zipf_frequency
    except ImportError:
        zipf_frequency = None
    m = [x for x in meanings if x.lower() not in STOP] or meanings
    if zipf_frequency is None or len(m) < 2:
        return m
    freq = lambda x: min(zipf_frequency(p, "id") for p in x.split())  # noqa: E731
    known = [x for x in m if freq(x) > 0]
    return known or m


def main():
    if len(sys.argv) > 2 and sys.argv[1] == '--clean':
        return reclean(sys.argv[2])
    ok_k = kaikki()
    ok_f = freedict()
    indonesian_inverted()
    if not (ok_k or ok_f):
        sys.exit("no source could be read")
    rows = []
    for e in entries.values():
        m = clean(e["m"])
        if not m:
            continue
        rows.append(f'{e["word"]}\t{",".join(e["pos"][:3])}\t{"|".join(m[:MAX_MEANINGS])}')
    rows.sort(key=str.lower)
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("# Translog English-Indonesian dictionary. From Wiktionary (via kaikki.org) and FreeDict (WikDict).\n")
        f.write("# License: CC BY-SA 4.0 / GFDL. https://en.wiktionary.org/wiki/Wiktionary:Copyrights\n")
        f.write("\n".join(rows) + "\n")
    print(f"wrote {len(rows)} headwords to {OUT}")
    for w in ["swim", "happy", "angry", "tired", "ghost", "break a leg", "swamped", "run", "get", "awkward", "nail", "long shot", "hang out", "cringe"]:
        e = entries.get(w)
        print(f"  {w}: {clean(e['m'])[:MAX_MEANINGS] if e else '-'}")


def reclean(path):
    """Re-apply clean() to an existing dictionary file in place."""
    lines = open(path, encoding="utf-8").read().splitlines()
    out = []
    for line in lines:
        if line.startswith("#"):
            out.append(line)
            continue
        w, pos, m = line.split("\t")
        out.append(f"{w}\t{pos}\t{'|'.join(clean(m.split('|'))[:MAX_MEANINGS])}")
    open(path, "w", encoding="utf-8").write("\n".join(out) + "\n")
    print(f"cleaned {len(out)} lines")


if __name__ == "__main__":
    main()
