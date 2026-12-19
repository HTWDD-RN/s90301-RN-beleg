#!/usr/bin/env python3
"""Erzeugt aus den CSV-Dateien die Diagramme (SVG für README, PDF für LaTeX).

Aufruf: python3 experiments/plot.py   (benötigt matplotlib)

Theorie (B = 1397 Byte Nutzdaten pro Paket, d = mittlere Verzögerung je Richtung,
RTT = 2d, W = 10, p = Verlust je Richtung, P = 1 - (1-p)^2):
  SW  = B / RTT * (1-P)
  SR  = W * B / RTT * (1-P)
  GBN = W * B / RTT / (1 + W*P/(1-P))
  Proxy-Grenze = B / d * (1-p): Der ChannelProxy verzögert die Pakete einer
  Richtung nacheinander, er lässt also im Mittel nur ein Paket pro d durch.
  SW mit Timeout T = B / (RTT + P/(1-P) * T): jeder Verlust kostet den Timeout
  T = 1 s statt einer RTT (Verlustmessung mit festem Timeout).
"""
import csv, os
from collections import defaultdict
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

DIR = os.path.dirname(os.path.abspath(__file__))
B, W = 1397, 10
KIB = 1024


def load(name, xkey):
    data = defaultdict(list)                     # (protocol, x) -> Durchsätze
    for row in csv.DictReader(open(os.path.join(DIR, name))):
        if row["success"] == "1":
            data[(row["protocol"], float(row[xkey]))].append(float(row["throughput_KiB_s"]))
    return data


def measured(ax, data, scale, style):
    for proto, color in (("SW", "tab:blue"), ("GBN", "tab:red")):
        xs = sorted(x for p, x in data if p == proto)
        mean = [sum(data[(proto, x)]) / len(data[(proto, x)]) for x in xs]
        lo = [m - min(data[(proto, x)]) for m, x in zip(mean, xs)]
        hi = [max(data[(proto, x)]) - m for m, x in zip(mean, xs)]
        ax.errorbar([x * scale for x in xs], mean, yerr=[lo, hi], color=color, marker="o",
                    capsize=3, label=f"{proto} gemessen" + (f" (W={W})" if proto == "GBN" else ""))


def theory(ax, xs, funcs):
    styles = {"SW Theorie": ("tab:blue", "--"), "GBN Theorie": ("tab:red", "--"),
              "SR Theorie": ("tab:green", ":"), "GBN/SR Theorie": ("tab:green", "--"),
              "Proxy-Grenze": ("gray", "-."), "SW mit 1-s-Timeout": ("tab:blue", "-")}
    for label, f in funcs.items():
        color, ls = styles[label]
        ax.plot(xs, [f(x) for x in xs], color=color, linestyle=ls, label=label)


def save(fig, name):
    fig.tight_layout()
    for ext in ("svg", "pdf"):
        fig.savefig(os.path.join(DIR, f"{name}.{ext}"))


# Durchsatz über der Verzögerung (ohne Verlust)
fig, ax = plt.subplots(figsize=(8, 5))
measured(ax, load("throughput-delay.csv", "delay_ms"), 1, None)
ds = range(10, 101)
theory(ax, ds, {"SW Theorie": lambda d: B / (2 * d / 1000) / KIB,
                "GBN/SR Theorie": lambda d: W * B / (2 * d / 1000) / KIB,
                "Proxy-Grenze": lambda d: B / (d / 1000) / KIB})
ax.set(xlabel="mittlere Verzögerung je Richtung (ms)", ylabel="Durchsatz (KiB/s)", yscale="log",
       title="Durchsatz über der Verzögerung (0 % Verlust, 50 KiB)")
ax.grid(True, which="both", alpha=0.3)
ax.legend()
save(fig, "throughput-delay")

# Durchsatz über der Verlustrate (10 ms Verzögerung)
fig, ax = plt.subplots(figsize=(8, 5))
measured(ax, load("throughput-loss.csv", "loss_each_direction"), 100, None)
R = B / 0.020 / KIB
P = lambda p: 1 - (1 - p) ** 2
ps = [i / 100 for i in range(0, 51)]
theory(ax, [p * 100 for p in ps], {
    "SW Theorie": lambda x: R * (1 - P(x / 100)),
    "GBN Theorie": lambda x: W * R / (1 + W * P(x / 100) / (1 - P(x / 100))),
    "SR Theorie": lambda x: W * R * (1 - P(x / 100)),
    "Proxy-Grenze": lambda x: B / 0.010 * (1 - x / 100) / KIB,
    "SW mit 1-s-Timeout": lambda x: B / (0.020 + P(x / 100) / (1 - P(x / 100)) * 1.0) / KIB})
ax.set(xlabel="Paketverlust je Richtung (%)", ylabel="Durchsatz (KiB/s)", yscale="log",
       title="Durchsatz über der Verlustrate (10 ms Verzögerung, 10 KiB, fester 1-s-Timeout)")
ax.grid(True, which="both", alpha=0.3)
ax.legend(fontsize=8)
save(fig, "throughput-loss")
