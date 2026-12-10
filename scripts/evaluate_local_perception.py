"""Train a small offline screen classifier on original synthetic layouts.

The final theme is held out. Only measurements from controlled synthetic screens
are produced. This experiment does not grant authority to interact with a screen.
"""
import argparse
import json
import random
import statistics
import time
from pathlib import Path

from PIL import Image, ImageDraw


CLASSES = ("settings", "dialog", "list", "loading")
THEMES = ((18, 208), (236, 35), (34, 171), (219, 73))
WIDTH, HEIGHT = 96, 160


def example(state, theme, seed):
    rng = random.Random(seed)
    base, ink = THEMES[theme]
    image = Image.new("L", (WIDTH, HEIGHT), base + rng.randint(-8, 8))
    draw = ImageDraw.Draw(image)
    left = rng.randint(8, 15)
    top = rng.randint(11, 25)
    if state in ("settings", "list"):
        for row in range(rng.randint(5, 8)):
            y = top + row * rng.choice((12, 13, 14))
            draw.rectangle((left, y, rng.randint(52, 79), y + 3), fill=ink)
            if state == "settings":
                draw.rounded_rectangle((73, y - 1, 85, y + 5), radius=2, fill=ink)
        if state == "settings":
            draw.rectangle((left, 5, 68, 10), fill=ink)
    elif state == "dialog":
        y = rng.randint(41, 58)
        draw.rounded_rectangle((left, y, WIDTH - left, y + 59), radius=6, outline=ink, width=3)
        draw.rectangle((left + 8, y + 12, WIDTH - left - 10, y + 18), fill=ink)
        draw.rectangle((WIDTH - left - 22, y + 47, WIDTH - left - 8, y + 52), fill=ink)
    else:
        radius = rng.randint(8, 12)
        draw.arc((48 - radius, 79 - radius, 48 + radius, 79 + radius), rng.randrange(60), 285, fill=ink, width=3)
    if rng.randrange(2):
        draw.rectangle((4, 145, rng.randrange(10, 45), 146), fill=ink)
    return image


def features(image):
    background = image.getpixel((0, 0))
    density = image.point(lambda pixel: min(255, abs(pixel - background) * 2))
    return [pixel / 255 for pixel in density.resize((8, 12), Image.Resampling.BOX).tobytes()]


def squared_distance(left, right):
    return sum((a - b) ** 2 for a, b in zip(left, right))


def train():
    weights = {}
    for state in CLASSES:
        rows = [features(example(state, theme, i)) for theme in range(3) for i in range(60)]
        weights[state] = [statistics.mean(column) for column in zip(*rows)]
    return weights


def evaluate(weights):
    confusion = dict.fromkeys(CLASSES)
    latency = []
    for expected in CLASSES:
        confusion[expected] = dict.fromkeys(CLASSES, 0)
        for index in range(60):
            image = example(expected, 3, 1_000 + index)
            start = time.perf_counter_ns()
            observed = features(image)
            selected = min(CLASSES, key=lambda state: squared_distance(weights[state], observed))
            latency.append((time.perf_counter_ns() - start) / 1_000_000)
            confusion[expected][selected] += 1
    correct = sum(confusion[state][state] for state in CLASSES)
    scores = {}
    for state in CLASSES:
        tp = confusion[state][state]
        precision = tp / max(1, sum(row[state] for row in confusion.values()))
        recall = tp / sum(confusion[state].values())
        scores[state] = {"precision": precision, "recall": recall,
                         "f1": 2 * precision * recall / max(1e-9, precision + recall)}
    return {"holdout": "unseen synthetic theme and seeds", "examples": len(latency),
            "accuracy": correct / len(latency), "majority_class_baseline": 0.25,
            "median_ms_cpu": statistics.median(latency), "confusion": confusion, "scores": scores}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, help="Optional local JSON output for trained centroids")
    args = parser.parse_args()
    weights = train()
    if args.model is not None:
        args.model.write_text(json.dumps({"version": 1, "centroids": weights}), encoding="utf-8")
    print(json.dumps(evaluate(weights), indent=2))


if __name__ == "__main__":
    main()
