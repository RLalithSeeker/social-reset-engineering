"""Trains the sorter that reads a reason on the phone: python train.py [--final]

Letter groups and word pairs are hashed into a fixed number of slots, and a logistic regression
gives each slot a weight per label. ReasonSorter.kt computes the same slots, so any change to
`slots` has to be made there too; ReasonSorterTest compares both sides through parity.tsv.

check.tsv is written by hand. Choose settings with its "tune" half only. The "final" half is
looked at with --final, once per model, and is the number to quote.
"""
import json
import math
import re
import struct
import sys
from collections import Counter
from pathlib import Path

import numpy as np
from scipy.sparse import csr_matrix
from sklearn.linear_model import LogisticRegression

HERE = Path(__file__).parent
RESOURCES = HERE.parent / "android/app/src"
LABELS = ["NEED", "URGE", "BREAK", "VAGUE"]  # the order of the weights in the file
SLOTS = 1 << 15
FLOOR = 0.45  # below this the sorter says VAGUE; the same number is in ReasonSorter.kt


def clean(text):
    return " ".join(re.sub(r"[^a-z0-9' ]", " ", text.lower().replace("\u2019", "'")).split())


def slot(feature):
    h = 0
    for c in feature:
        h = (31 * h + ord(c)) & 0xFFFFFFFF
    return (h ^ (h >> 15)) & (SLOTS - 1)


def slots(text):
    words = clean(text).split()
    found = Counter()
    for word in words:
        padded = f" {word} "
        for size in range(2, 6):
            for start in range(len(padded) - size + 1):
                found[slot(padded[start:start + size])] += 1
        found[slot("w:" + word)] += 1
    for first, second in zip(words, words[1:]):
        found[slot(f"p:{first} {second}")] += 1
    weights = {s: 1 + math.log(n) for s, n in found.items()}
    length = math.sqrt(sum(w * w for w in weights.values())) or 1.0
    return {s: w / length for s, w in weights.items()}


def matrix(texts):
    rows = [slots(t) for t in texts]
    data = [(i, s, w) for i, row in enumerate(rows) for s, w in row.items()]
    i, s, w = zip(*data)
    return csr_matrix((w, (i, s)), shape=(len(rows), SLOTS))


def with_minutes(rows):
    """How long somebody wants to stay says nothing about why, so every kind gets some of it."""
    lengths = ["1 minute", "5 min", "5 minutes", "10 min", "10 minutes", "10m", "ten minutes", "15 minutes", "20 min", "half an hour",
               "30 minutes", "an hour", "1 hour", "5 minute ke liye", "das minute", "10 min bas", "aadha ghanta"]
    return rows + [[r[0], r[1], f"{r[2]} {lengths[i // 3 % len(lengths)]}"] for i, r in enumerate(rows) if i % 3 == 0]


def fit(rows):
    rows = with_minutes(rows)
    model = LogisticRegression(C=10, max_iter=3000, class_weight="balanced").fit(matrix([r[2] for r in rows]), [r[1] for r in rows])
    order = [list(model.classes_).index(label) for label in LABELS]
    coef, bias = model.coef_[order], model.intercept_[order]
    scale = np.abs(coef).max() / 127
    return np.round(coef / scale).astype(np.int8), bias.astype(np.float32), np.float32(scale)


def chances(model, text):
    weights, bias, scale = model
    score = bias.astype(float).copy()
    for s, w in slots(text).items():
        score += weights[:, s] * float(scale) * w
    e = np.exp(score - score.max())
    return e / e.sum()


def label(model, text):
    p = chances(model, text)
    return LABELS[p.argmax()] if clean(text) and p.max() >= FLOOR else "VAGUE"


def report(name, rows, guesses):
    def part(keep):
        chosen = [(r[1], g) for r, g in zip(rows, guesses) if keep(r)]
        return f"{sum(a == b for a, b in chosen)}/{len(chosen)}"
    refused = sum(r[1] == "NEED" and g == "URGE" for r, g in zip(rows, guesses))
    let_in = sum(r[1] == "URGE" and g in ("NEED", "BREAK") for r, g in zip(rows, guesses))
    print(name, "all", part(lambda r: True), "| English", part(lambda r: r[0] == "en"), "| Hinglish", part(lambda r: r[0] == "hi"),
          "|", " ".join(f"{k} {part(lambda r, k=k: r[1] == k)}" for k in LABELS), f"| need refused {refused}, urge let in {let_in}")


def main():
    check = [line.split("\t") for line in (HERE / "check.tsv").read_text("utf8").splitlines()]
    known = {clean(row[3]) for row in check}
    rows, seen = [], set()
    for line in (HERE / "sentences.jsonl").read_text("utf8").splitlines():
        row = json.loads(line)
        key = clean(row[2])
        if key and key not in known and key not in seen:
            seen.add(key)
            rows.append(row)
    print("sentences", len(rows), dict(Counter(r[1] for r in rows)))

    fold = np.random.default_rng(0).integers(0, 5, len(rows))
    guesses = [None] * len(rows)
    for k in range(5):
        model = fit([r for r, f in zip(rows, fold) if f != k])
        for i in np.flatnonzero(fold == k):
            guesses[i] = label(model, rows[i][2])
    report("held-out fifths:", rows, guesses)

    model = fit(rows)
    for half in ["tune"] + ["final"] * ("--final" in sys.argv):
        part = [row[1:] for row in check if row[0] == half]
        guesses = [label(model, r[2]) for r in part]
        report(f"{half}:", part, guesses)
        if half == "tune":
            for r, g in zip(part, guesses):
                if r[1] != g:
                    print("   ", r[1], "read as", g, "|", r[2])

    weights, bias, scale = model
    out = RESOURCES / "main/resources/reasons.bin"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(struct.pack(">5f", *bias, scale) + weights.tobytes())
    sample = [row[3] for row in check if row[0] == "tune"] + ["", "🙂🙂", "I can\u2019t stop", "KAAM  hai!!"]
    parity = RESOURCES / "test/resources/parity.tsv"
    parity.parent.mkdir(parents=True, exist_ok=True)
    parity.write_text("".join(f"{t}\t{label(model, t)}\t" + " ".join(f"{p:.4f}" for p in chances(model, t)) + "\n" for t in sample), "utf8", newline="\n")
    print("wrote", out.name, out.stat().st_size, "bytes")


if __name__ == "__main__":
    main()
