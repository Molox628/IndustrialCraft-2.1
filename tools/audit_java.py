#!/usr/bin/env python3
"""Compare the Java files included by sourceZip with local reference sources.

Run from a checkout with Python 3.9+. --original accepts a Java file, directory
or source ZIP and can be repeated. Paths in reports are relative to each tree.
No excerpts or source text are printed. Candidates require human inspection.
The scan looks for long, locally aligned runs of lexical tokens. The structural
pass tolerates consistent identifier changes. Comment/literal passes use words.
This is a heuristic, not a complete parser or proof of authorship.
"""
import argparse
from collections import Counter, defaultdict
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import sys
from zipfile import ZipFile, BadZipFile


ROOT = Path(__file__).resolve().parents[1]
PUBLISHED = ("api/src", "common/src", "fabric/src", "neoforge/src", "tools")
IGNORE = {".git", ".gradle", ".work", "__pycache__", "build"}
WORDS = set(("abstract assert boolean break byte case catch char class const continue default do double "
             "else enum extends final finally float for goto if implements import instanceof int interface "
             "long native new package private protected public return short static strictfp super switch "
             "synchronized this throw throws transient try void volatile while true false null record "
             "sealed permits var yield").split())
LEX = re.compile(
    r'(?P<comment>//[^\n]*|/\*[\s\S]*?\*/)|'
    r'(?P<string>"""(?:\\.|(?!""")[\s\S])*?"""|"(?:\\.|[^"\\\n])*")|'
    r"(?P<char>'(?:\\.|[^'\\\n])*')|"
    r'(?P<name>(?:[^\W\d]|\$)[\w$]*)|'
    r'(?P<number>\d[\w.]*)|'
    r'(?P<op>>>>=|>>>|>>=|<<=|==|!=|<=|>=|&&|\|\||\+\+|--|->|::|[-+*/%&|^]=|\S)')
PROSE = re.compile(r"[^\W_]+", re.UNICODE)
CONTROL = set("if else for while do switch case try throw catch assert instanceof ->".split())
OPS = set("+ - * / % ^ | & ! ~ == != <= >= ? && || ++ -- += -= *= /= %= &= |= ^=".split())
# seed length, target stride, minimum aligned tokens/words, minimum characters
RULES = {"exact": (12, 6, 22, 72), "structure": (15, 7, 42, 116),
         "comment": (6, 3, 10, 44), "literal": (6, 3, 10, 44)}
MAX_COMMON_SEED = 48
MAX_GAP = 10
MIN_COVERAGE = 0.82


def published(parts):
    return any(tuple(parts[:len(prefix.split("/"))]) == tuple(prefix.split("/")) for prefix in PUBLISHED)


def java_files(path, distribution=False):
    """Enumerate sources without following links or extracting archive entries."""
    path = Path(path)
    if path.is_file() and path.suffix.lower() == ".zip":
        with ZipFile(path) as jar:
            for entry in sorted(jar.infolist(), key=lambda e: e.filename):
                name = PurePosixPath(entry.filename)
                if name.suffix != ".java" or IGNORE.intersection(name.parts):
                    continue
                if name.is_absolute() or ".." in name.parts:
                    raise ValueError("Unexpected archive path")
                if distribution:
                    parts = name.parts if published(name.parts) else name.parts[1:]
                    if not published(parts):
                        continue
                    name = PurePosixPath(*parts)
                yield str(name), jar.read(entry).decode("utf-8-sig")
    elif path.is_file() and path.suffix == ".java":
        yield path.name, path.read_text(encoding="utf-8-sig")
    elif path.is_dir():
        for root in ([path / prefix for prefix in PUBLISHED] if distribution else [path]):
            if root.is_symlink():
                continue
            for base, folders, names in os.walk(root):
                folders[:] = sorted(set(folders) - IGNORE)
                for name in sorted(names):
                    f = Path(base) / name
                    if name.endswith(".java") and not f.is_symlink():
                        yield f.relative_to(path).as_posix(), f.read_text(encoding="utf-8-sig")
    else:
        raise ValueError(f"Expected a source directory, Java file or source ZIP: {path.name}")


@dataclass(eq=False)
class Fragment:
    path: str
    tokens: tuple
    lines: list
    shape: tuple


def fragment(path, tokens, lines, shape=None):
    tokens = tuple(tokens)
    return Fragment(path, tokens, lines, tuple(shape) if shape is not None else tokens)


def scan(path, text):
    """Keep line positions. Ignore whitespace, imports and package declarations."""
    code, shape, positions, notes = [], [], [], []
    previous = 0
    line = 1
    skip = False
    for m in LEX.finditer(text):
        line += text.count("\n", previous, m.start())
        value = m.group()
        first = line
        line += value.count("\n")
        previous = m.end()
        if m.lastgroup == "comment" or m.lastgroup == "string":
            kind = "comment" if m.lastgroup == "comment" else "literal"
            # Combine adjacent line comments or split string literals only.
            if (not notes or notes[-1][0] != kind or first > notes[-1][1] + 1
                    or text[notes[-1][2]:m.start()].strip() != ("" if kind == "comment" else "+")):
                notes.append([kind, line, previous, [], []])
            group = notes[-1]
            # Rejoin a word split inside a pair of concatenated quoted strings.
            merge = (kind == "literal" and group[3] and group[2] < m.start()
                     and PROSE.fullmatch(text[group[2]-2]) and PROSE.fullmatch(value[1]))
            group[1:3] = line, previous
            for offset, part in enumerate(value.split("\n")):
                words = PROSE.findall(part.casefold())
                if merge and not offset and words:
                    group[3][-1] += words.pop(0)
                group[3].extend(words)
                group[4].extend([first + offset] * len(words))
            if kind == "comment":
                continue
        if not code and value in ("package", "import"):
            skip = True
        if skip:
            skip = value != ";"
            continue
        value = sys.intern(value)
        code.append(value)
        positions.append(first)
        shape.append("<name>" if m.lastgroup == "name" and value not in WORDS else value)
    if code:
        piece = fragment(path, code, positions, shape)
        yield "exact", piece
        yield "structure", piece
    for kind, _, _, tokens, locations in notes:
        if len(tokens) >= RULES[kind][2]:
            yield kind, fragment(path, tokens, locations)


def seeds(piece, kind, step):
    data = piece.shape if kind == "structure" else piece.tokens
    size = RULES[kind][0]
    for pos in range(0, len(data) - size + 1, step):
        yield pos, data[pos:pos+size]


def extend(index, reference, kind):
    """Every seed is compared as a tuple, so a hash collision cannot produce a hit."""
    raw = kind != "structure"
    right = reference.tokens if raw else reference.shape
    length = RULES[kind][0]
    ends, runs = {}, defaultdict(list)
    for y, seed in seeds(reference, kind, 1):
        anchors = index.get(seed)
        if not anchors:
            continue
        for piece, x in anchors:
            diagonal = piece, y - x
            if ends.get(diagonal, 0) > x:
                continue
            left = piece.tokens if raw else piece.shape
            i, j = x, y
            while i and j and left[i-1] == right[j-1]:
                i -= 1
                j -= 1
            size = length + x - i
            while i + size < len(left) and j + size < len(right) and left[i+size] == right[j+size]:
                size += 1
            ends[diagonal] = i + size
            runs[piece].append((i, j, size))
    return runs


def chains(runs):
    """Include contiguous runs and adjacent runs separated by small edits."""
    runs.sort()
    for n, first in enumerate(runs):
        chain = [first]
        yield chain
        i, j, length = first
        x, y = i + length, j + length
        for k in range(n + 1, len(runs)):
            a, b, count = runs[k]
            if a > x + MAX_GAP:
                break
            # Maximal runs can overlap on punctuation either side of an edit.
            overlap = max(0, x - a, y - b)
            a, b, count = a + overlap, b + overlap, count - overlap
            if a > x + MAX_GAP or b > y + MAX_GAP or count < 4:
                continue
            chain.append((a, b, count))
            x, y = a + count, b + count
            yield chain


def routine(tokens):
    """Mark simple declarations, field access and initialization for separate review."""
    kinds = set(tokens)
    if kinds.intersection(CONTROL | OPS):
        return False
    # Generic fields initialized with a new collection are extremely common.
    visibility = {"public", "private", "protected"}
    if "new" in kinds:
        if not kinds.intersection(visibility) or "{" in kinds or "return" in kinds:
            return False
        return tokens.count("new") >= 2 and "<" in kinds and ">" in kinds
    if "[" in kinds and ("=" in kinds or "return" in kinds):
        return False
    for i, token in enumerate(tokens):
        if token != "(" or i < 1:
            continue
        if tokens[i-1] in ("super", "this"):
            continue
        if i > 1 and tokens[i-2] in (".", "=", "return", "(", ","):
            return False
        # Bare calls as statements are significant. Keep method signatures
        # and simple constructor declarations in the low-priority category.
        if (i == 1 or tokens[i-2] in (";", "{", "}")) and not tokens[i-1][0].isupper():
            return False
    return True


def candidate(piece, ref, kind, chain):
    a, b, _ = chain[0]
    x, y, size = chain[-1]
    end, stop = x + size, y + size
    matched = sum(run[2] for run in chain)
    extent = max(end-a, stop-b)
    _, _, minimum, chars = RULES[kind]
    if matched < minimum or matched / extent < MIN_COVERAGE:
        return None
    tokens = piece.tokens[a:end]
    if min(sum(map(len, tokens)), sum(map(len, ref.tokens[b:stop]))) < chars:
        return None
    result = kind
    level = "review"
    if kind in ("exact", "structure"):
        if routine(tokens) and routine(ref.tokens[b:stop]):
            level = "routine"
        if kind == "structure":
            # Repeated identifiers must have a consistent correspondence in both directions.
            pairs = Counter((piece.tokens[i+d], ref.tokens[j+d]) for i, j, z in chain
                            for d in range(z) if piece.shape[i+d] == "<name>")
            if not pairs or all(p == q for p, q in pairs):
                return None
            forward, backward = {}, {}
            for (p, q), cnt in pairs.items():
                forward[p] = max(cnt, forward.get(p, 0))
                backward[q] = max(cnt, backward.get(q, 0))
            consistency = min(sum(forward.values()), sum(backward.values())) / sum(pairs.values())
            if consistency < 0.85:
                return None
            # A run of identical no-argument dispatches on unrelated receivers
            # is a frequent collision in structural matching of initialization.
            if not set(tokens).intersection(CONTROL | OPS):
                calls = [tokens[k-1] for k in range(2, len(tokens)-1)
                         if tokens[k-2] == "." and tokens[k:k+2] == ("(", ")")]
                if len(calls) >= 4 and len(set(calls)) == 1 and len(calls) == tokens.count("("):
                    level = "routine"
            result = "renamed"
        elif len(chain) > 1:
            result = "near"
    return dict(level=level, kind=result, target=piece.path, line=piece.lines[a], end=piece.lines[end-1],
                reference=ref.path, ref_line=ref.lines[b], ref_end=ref.lines[stop-1],
                matched=matched, coverage_pct=round(100*matched/extent, 1))


def distinct(candidates):
    # Retain the longest match for overlapping anchors in the same file pair.
    kept = []
    for row in sorted(candidates, key=lambda f: (f["level"], -f["matched"], -f["coverage_pct"], f["kind"])):
        if any(row["line"] >= other["line"] and row["end"] <= other["end"]
               and max(row["ref_line"], other["ref_line"]) <= min(row["ref_end"], other["ref_end"])
               and (row["kind"] == other["kind"] or
                    not {row["kind"], other["kind"]}.intersection({"comment", "literal"}))
               for other in kept):
            continue
        kept.append(row)
    return kept


def corpus_sha256(files):
    """Hash the sorted UTF-8 relative path and content hash of each Java input."""
    digest = hashlib.sha256()
    for path, item in sorted(files):
        digest.update(path.encode("utf-8") + b"\x00" + item)
    return digest.hexdigest()


def audit(targets, references):
    index = {k: {} for k in RULES}
    parts = Counter()
    files = []
    for path, source in targets:
        files.append((path, hashlib.sha256(source.encode("utf-8")).digest()))
        groups = path.split("/")[:-1]
        parts["/".join(groups[:2 if groups and groups[0] == "tools" else 3])] += 1
        for kind, piece in scan(path, source):
            table = index[kind]
            for pos, seed in seeds(piece, kind, RULES[kind][1]):
                anchors = table.setdefault(seed, [])
                if anchors is None:
                    continue
                if len(anchors) >= MAX_COMMON_SEED:
                    table[seed] = None
                else:
                    anchors.append((piece, pos))
    if not files:
        raise ValueError("No published Java files found")
    counts, findings = [], []
    for label, sources in references:
        paths = []
        for path, source in sources:
            paths.append((path, hashlib.sha256(source.encode("utf-8")).digest()))
            by_pair = defaultdict(list)
            for kind, reference in scan(label+"/"+path, source):
                for piece, runs in extend(index[kind], reference, kind).items():
                    for chain in chains(runs):
                        result = candidate(piece, reference, kind, chain)
                        if result is not None:
                            by_pair[piece.path].append(result)
            for pair in by_pair.values():
                findings.extend(distinct(pair))
        if not paths:
            raise ValueError(f"No Java files found in {label}")
        counts.append({"id": label, "java_files": len(paths), "corpus_sha256": corpus_sha256(paths)})
    findings.sort(key=lambda f: (f["level"], f["target"], f["line"], f["reference"], f["ref_line"]))
    return {"published_files": len(files), "corpus_sha256": corpus_sha256(files),
            "groups": dict(sorted(parts.items())), "references": counts,
            "thresholds": {k: dict(seed=a, stride=b, min_match=c, min_chars=d)
                           for k, (a,b,c,d) in RULES.items()},
            "common_seeds_skipped": {k: sum(v is None for v in idx.values()) for k, idx in index.items()},
            "min_coverage": MIN_COVERAGE, "max_gap": MAX_GAP,
            "review": sum(r["level"] == "review" for r in findings),
            "routine": sum(r["level"] == "routine" for r in findings),
            "findings": findings}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT, help="Project directory or sourceZip archive")
    parser.add_argument("--original", action="append", type=Path,
                        help="Reference source directory, Java file or ZIP (default ../ic2_1.12.2/src/main/java)")
    parser.add_argument("--json", "--output", type=Path, help="Save a metadata-only JSON report")
    parser.add_argument("--include-routine", action="store_true", help="Also list boilerplate candidates")
    parser.add_argument("--fail-on-findings", action="store_true", help="Return 1 on review candidates")
    opts = parser.parse_args()
    originals = opts.original or [ROOT.parent / "ic2_1.12.2/src/main/java"]
    try:
        result = audit(java_files(opts.root, True),
                       [(f"source{n}", java_files(source)) for n, source in enumerate(originals, 1)])
    except (OSError, ValueError, BadZipFile) as error:
        parser.error(str(error))
    if not opts.include_routine:
        result["findings"] = [r for r in result["findings"] if r["level"] != "routine"]
    if opts.json:
        opts.json.write_text(json.dumps(result, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    print("Java files", result["published_files"], "reference files", sum(x["java_files"] for x in result["references"]),
          "review", result["review"], "routine", result["routine"])
    for row in result["findings"]:
        print("{level} {kind} {target}:{line}-{end} {reference}:{ref_line}-{ref_end} "
              "aligned={matched} coverage={coverage_pct}%".format(**row))
    return int(opts.fail_on_findings and result["review"] > 0)


if __name__ == "__main__":
    sys.exit(main())
