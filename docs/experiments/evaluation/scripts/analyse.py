#!/usr/bin/env python3
"""Computes the tables and figures of Experiments 1-3 from the saved results (PROTOCOL.md).

Inputs (per app, latest run folder under results/exp1/<app>/; for Experiments 2-3 the latest one with verifications.tsv):
  ground-truth/<app>.csv, labels.tsv (hand labels of every problem), b1-labels.tsv (hand labels of the B1 top 10),
  suggestions.tsv, verifications.tsv and verifications/*.json (written by verify.sh).
Outputs: results/summary.md, results/exp1-defects.csv, results/exp2-3-suggestions.csv, results/figures/*.png.
Run: python3 -I docs/experiments/evaluation/scripts/analyse.py
"""
import csv
import glob
import json
import math
import os
import statistics
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
APPS = ["petclinic", "realworld", "jhipster"]
NAMES = {"petclinic": "PetClinic", "realworld": "RealWorld", "jhipster": "JHipster"}
IMPLEMENTED = {"C01", "C02", "C03", "C05", "C06", "C07", "C08", "C09"}


def tsv(path):
    with open(path, newline="") as f:
        return list(csv.DictReader(f, delimiter="\t"))


def latest(app):
    return sorted(glob.glob(os.path.join(ROOT, "results", "exp1", app, "*")))[-1]


def latest_verified(app):
    """Latest run with verifications: the third run repeated Experiment 1 only."""
    return os.path.dirname(sorted(glob.glob(os.path.join(ROOT, "results", "exp1", app, "*", "verifications.tsv")))[-1])


def f1(p, r):
    return 0 if p + r == 0 else 2 * p * r / (p + r)


def exp1():
    rows, per_app = [], {}
    for app in APPS:
        d = latest(app)
        with open(os.path.join(ROOT, "ground-truth", app + ".csv"), newline="") as f:
            gt = [g for g in csv.DictReader(f) if g["origin"] != "control"]
        labels = tsv(os.path.join(d, "labels.tsv"))
        b1 = tsv(os.path.join(d, "b1-labels.tsv"))
        detected = {l["defect"] for l in labels if l["label"] == "TP-defect"}
        b1_found = {b["defect"] for b in b1 if b["defect"] != "-"}
        for g in gt:
            rows.append({"app": app, "id": g["id"], "origin": g["origin"], "check": g["check"],
                         "implemented": g["check"] in IMPLEMENTED,
                         "platform": g["id"] in detected, "b1": g["id"] in b1_found})
        counted = [l for l in labels if l["label"] != "CHATTY"]
        tp = sum(1 for l in counted if l["label"] in ("TP-defect", "TP-other"))
        per_app[app] = {
            "defects": len(gt), "injected": sum(g["origin"] == "injected" for g in gt),
            "natural": sum(g["origin"] == "natural" for g in gt),
            "detected": sum(r["platform"] for r in rows if r["app"] == app),
            "b1_found": sum(r["b1"] for r in rows if r["app"] == app),
            "reported": len(counted), "tp": tp, "fp": len(counted) - tp,
            "tp_other": sum(l["label"] == "TP-other" for l in counted),
            "chatty": sum(l["label"] == "CHATTY" for l in labels),
            "b1_tp": len([b for b in b1 if b["defect"] != "-"]), "b1_n": len(b1),
        }
    with open(os.path.join(ROOT, "results", "exp1-defects.csv"), "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)
    return rows, per_app


def load_json(path):
    try:
        with open(path) as f:
            return json.load(f)
    except FileNotFoundError:
        return None


def exp23():
    out = []
    for app in APPS:
        d = latest_verified(app)
        vpath = os.path.join(d, "verifications.tsv")
        sugg = {s["id"]: s for s in tsv(os.path.join(d, "suggestions.tsv"))}
        for v in tsv(vpath):
            sid = v["suggestion"]
            final = v["exp2_attempt2"] if v["exp2_attempt1"] == "INCONCLUSIVE" else v["exp2_attempt1"]
            res2 = load_json(os.path.join(d, "verifications", f"{sid}-exp2-a2.json")) \
                if v["exp2_attempt1"] == "INCONCLUSIVE" else None
            res2 = res2 or load_json(os.path.join(d, "verifications", f"{sid}-exp2-a1.json"))
            res3 = load_json(os.path.join(d, "verifications", f"{sid}-exp3.json"))
            s = sugg.get(sid, {})
            out.append({
                "app": app, "suggestion": sid, "kind": v["kind"],
                "change": s.get("index_ddl") or ("GROUP BY query" if "GROUP BY" in s.get("summary", "") else None) or ("@BatchSize(size = %s)" % s.get("batch") if s.get("batch") else s.get("summary", "")),
                "exp2_verdict": final,
                "exp2_ratio": res2 and res2.get("ratio"), "exp2_lo": res2 and res2.get("ciLower"),
                "exp2_hi": res2 and res2.get("ciUpper"), "exp2_cv": res2 and res2.get("baselineCv"),
                "before_ms": res2 and (res2.get("before") or {}).get("medianMs"),
                "after_ms": res2 and (res2.get("after") or {}).get("medianMs"),
                "exp3_verdict": v["exp3_independent"],
                "exp3_ratio": res3 and res3.get("ratio"), "exp3_lo": res3 and res3.get("ciLower"),
                "exp3_hi": res3 and res3.get("ciUpper"), "exp3_cv": res3 and res3.get("baselineCv"),
            })
    if out:
        with open(os.path.join(ROOT, "results", "exp2-3-suggestions.csv"), "w", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(out[0].keys()))
            w.writeheader()
            w.writerows(out)
    return out


def classify(lo, hi):
    """Effect class of one verification from its 95% interval of the after/before ratio (ADR 0006)."""
    if lo is None or hi is None:
        return "no measurement"
    if lo > 1.05:
        return "harmful"
    if hi < 0.95:
        return "faster"
    return "no clear effect"


def verdict(res, rule="0070"):
    """Verdict from the saved numbers by the rule of ADR 0006, of ADR 0070 (the runs were made with it) or ADR 0074."""
    lo, hi = res["ciLower"], res["ciUpper"]
    if rule == "0074":
        if hi < 0.95:
            return "IMPROVES"
        if lo > 1.05:
            return "DEGRADES"
        return "NEUTRAL" if lo >= 0.95 and hi <= 1.05 else "INCONCLUSIVE"
    if res["baselineCv"] > res["cvLimit"] and not (rule == "0070" and (hi < 0.80 or lo > 1.25)):
        return "INCONCLUSIVE"
    if hi < 1:
        return "IMPROVES"
    if lo > 1:
        return "DEGRADES"
    return "NEUTRAL" if lo >= 0.95 and hi <= 1.05 else "INCONCLUSIVE"


def repeatability():
    """First verdict of Experiment 2 against Experiment 3 (20 runs each), for every rule on the same runs."""
    pairs = []
    for app in APPS:
        d = latest_verified(app)
        for s in tsv(os.path.join(d, "suggestions.tsv")):
            first, again = (load_json(os.path.join(d, "verifications", f"{s['id']}-{x}.json"))
                            for x in ("exp2-a1", "exp3"))
            if first and again:
                if verdict(first) != first["verdict"] or verdict(again) != again["verdict"]:
                    raise ValueError(f"{app} #{s['id']}: saved verdict differs from the rule of ADR 0070")
                pairs.append((app, s["id"], first, again))
    return pairs


def pct(a, b):
    return "-" if b == 0 else f"{100 * a / b:.0f}%"


def fmt(x, n=3):
    return "-" if x is None else f"{x:.{n}f}"


def figures(rows, per_app, sv):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    import matplotlib.patches
    figdir = os.path.join(ROOT, "results", "figures")
    os.makedirs(figdir, exist_ok=True)
    blue, orange, grey, ink, ink2 = "#257de0", "#f47230", "#9c9c9c", "#191919", "#666666"
    plt.rcParams.update({"font.size": 10, "axes.edgecolor": "#cccccc", "axes.labelcolor": ink2,
                         "xtick.color": ink2, "ytick.color": ink2, "axes.spines.top": False,
                         "axes.spines.right": False})

    # Figure 1: recall per app, platform vs B1 (grouped bars)
    fig, ax = plt.subplots(figsize=(6.4, 3.4), dpi=200)
    xs = range(len(APPS))
    w = 0.36
    p = [per_app[a]["detected"] / per_app[a]["defects"] for a in APPS]
    b = [per_app[a]["b1_found"] / per_app[a]["defects"] for a in APPS]
    ax.bar([x - w / 2 - 0.01 for x in xs], p, w, color=blue, label="Platform (P)")
    ax.bar([x + w / 2 + 0.01 for x in xs], b, w, color=orange, label="B1: top 10 by total time")
    for x, a, pv, bv in zip(xs, APPS, p, b):
        ax.text(x - w / 2 - 0.01, pv + 0.02, f"{per_app[a]['detected']}/{per_app[a]['defects']}", ha="center",
                color=ink, fontsize=9)
        ax.text(x + w / 2 + 0.01, bv + 0.02, f"{per_app[a]['b1_found']}/{per_app[a]['defects']}", ha="center",
                color=ink, fontsize=9)
    ax.set_xticks(list(xs), [NAMES[a] for a in APPS])
    ax.set_ylim(0, 1.12)
    ax.set_ylabel("Recall (defects found / defects)")
    ax.yaxis.grid(True, color="#eeeeee")
    ax.set_axisbelow(True)
    ax.legend(frameon=False, loc="lower right", fontsize=9)
    ax.set_title("Experiment 1: defects found, platform vs B1", color=ink, fontsize=11, loc="left")
    fig.tight_layout()
    fig.savefig(os.path.join(figdir, "exp1-recall.png"))
    plt.close(fig)

    # Figure 2: recall by check class, platform vs B1
    checks = sorted({r["check"] for r in rows}, key=lambda c: int(c[1:]))
    fig, ax = plt.subplots(figsize=(7.2, 3.4), dpi=200)
    xs = range(len(checks))
    pc = [sum(r["platform"] for r in rows if r["check"] == c) for c in checks]
    bc = [sum(r["b1"] for r in rows if r["check"] == c) for c in checks]
    nc = [sum(1 for r in rows if r["check"] == c) for c in checks]
    ax.bar([x - w / 2 - 0.01 for x in xs], [a / n for a, n in zip(pc, nc)], w, color=blue, label="Platform (P)")
    ax.bar([x + w / 2 + 0.01 for x in xs], [a / n for a, n in zip(bc, nc)], w, color=orange,
           label="B1: top 10 by total time")
    ax.set_xticks(list(xs), [f"{c}\n(n={n})" for c, n in zip(checks, nc)], fontsize=8)
    ax.set_ylim(0, 1.1)
    ax.set_ylabel("Recall")
    ax.yaxis.grid(True, color="#eeeeee")
    ax.set_axisbelow(True)
    ax.legend(frameon=False, loc="upper center", bbox_to_anchor=(0.5, -0.22), ncol=2, fontsize=9)
    ax.set_title("Experiment 1: recall by defect class (check id)", color=ink, fontsize=11, loc="left")
    fig.tight_layout()
    fig.savefig(os.path.join(figdir, "exp1-recall-by-check.png"))
    plt.close(fig)

    # Figure 3: ratio after/before with 95% interval for every verified suggestion (Experiment 2 and 3)
    meas = [s for s in sv if s["exp2_ratio"] is not None]
    if meas:
        meas.sort(key=lambda s: s["exp2_ratio"])
        fig, ax = plt.subplots(figsize=(7.2, 0.42 * len(meas) + 1.4), dpi=200)
        for i, s in enumerate(meas):
            y = i
            ax.plot([s["exp2_lo"], s["exp2_hi"]], [y + 0.12, y + 0.12], color=blue, lw=2)
            ax.plot([s["exp2_ratio"]], [y + 0.12], "o", color=blue, ms=5)
            if s["exp3_ratio"] is not None:
                ax.plot([s["exp3_lo"], s["exp3_hi"]], [y - 0.12, y - 0.12], color=orange, lw=2)
                ax.plot([s["exp3_ratio"]], [y - 0.12], "s", color=orange, ms=4)
        ax.axvspan(0.95, 1.05, color="#eeeeee", zorder=0)
        ax.axvline(1.0, color=grey, lw=1)
        ax.set_xscale("log")
        ax.set_yticks(range(len(meas)),
                      [f"{NAMES[s['app']]} #{s['suggestion']} {s['kind'].replace('_FIX', '').replace('CREATE_', '')}"
                       f" ({s['exp2_verdict'].lower()})" for s in meas], fontsize=8)
        ax.set_xlabel("Ratio of geometric means after/before (log scale; < 1 = faster)")
        ax.plot([], [], "o-", color=blue, label="Exp. 2 verification")
        ax.plot([], [], "s-", color=orange, label="Exp. 3 independent replay")
        ax.legend(frameon=False, loc="upper left", fontsize=8)
        ax.set_title("Experiments 2-3: effect per suggestion (95% interval)", color=ink, fontsize=11,
                     loc="left")
        fig.tight_layout()
        fig.savefig(os.path.join(figdir, "exp2-3-ratios.png"))
        plt.close(fig)

    # Figure 4: outcome of the independent replay (Exp. 3) for P and B2, share of suggestions
    if sv:
        groups = [("B2: every suggestion\n(no gate)", sv),
                  ("P: accepted\nby the gate", [s for s in sv if s["exp2_verdict"] == "IMPROVES"])]
        classes = [("faster", blue), ("no clear effect", grey), ("harmful", orange), ("no measurement", "#dddddd")]
        fig, ax = plt.subplots(figsize=(7.2, 2.4), dpi=200)
        for i, (name, g) in enumerate(groups):
            left = 0
            cls = [classify(s["exp3_lo"], s["exp3_hi"]) for s in g]
            for c, col in classes:
                n = cls.count(c)
                if n:
                    share = n / len(g)
                    ax.barh(i, share, left=left, color=col, edgecolor="white", linewidth=2, height=0.6)
                    ax.text(left + share / 2, i, str(n), ha="center", va="center", fontsize=9,
                            color="white" if col in (blue, orange) else ink)
                    left += share
        ax.set_yticks([0, 1], [g[0] for g in groups])
        ax.set_xlim(0, 1)
        ax.xaxis.set_major_formatter(matplotlib.ticker.PercentFormatter(1.0))
        handles = [matplotlib.patches.Patch(color=col, label=c) for c, col in classes]
        ax.legend(handles=handles, frameon=False, ncol=4, loc="upper center", bbox_to_anchor=(0.5, -0.25), fontsize=8)
        ax.set_title("Experiment 3: independent replay of each suggestion (count in bar)", color=ink, fontsize=11,
                     loc="left")
        fig.tight_layout()
        fig.savefig(os.path.join(figdir, "exp3-outcomes.png"))
        plt.close(fig)


def main():
    rows, per_app = exp1()
    sv = exp23()
    L = []
    L.append("# Results of Experiments 1-3 (generated by scripts/analyse.py; do not edit by hand)\n")
    L.append("## Experiment 1: detection (KPI1)\n")
    L.append("| App | Defects (injected + natural) | Platform found | B1 found | Reported problems (without C04) "
             "| TP (of them not in ground truth) | FP | C04 triage findings | B1 top-10 that are defects |")
    L.append("|---|---|---|---|---|---|---|---|---|")
    tot = {k: 0 for k in ["defects", "injected", "natural", "detected", "b1_found", "reported", "tp", "fp",
                          "tp_other", "chatty", "b1_tp", "b1_n"]}
    for a in APPS:
        s = per_app[a]
        for k in tot:
            tot[k] += s[k]
        L.append(f"| {NAMES[a]} | {s['defects']} ({s['injected']} + {s['natural']}) | {s['detected']} | "
                 f"{s['b1_found']} | {s['reported']} | {s['tp']} ({s['tp_other']}) | {s['fp']} | {s['chatty']} | "
                 f"{s['b1_tp']}/{s['b1_n']} |")
    L.append(f"| **All** | {tot['defects']} ({tot['injected']} + {tot['natural']}) | {tot['detected']} | "
             f"{tot['b1_found']} | {tot['reported']} | {tot['tp']} ({tot['tp_other']}) | {tot['fp']} | "
             f"{tot['chatty']} | {tot['b1_tp']}/{tot['b1_n']} |\n")
    rp, pp = tot["detected"] / tot["defects"], tot["tp"] / tot["reported"]
    rb, pb = tot["b1_found"] / tot["defects"], tot["b1_tp"] / tot["b1_n"]
    L.append("| Approach | Recall | Precision | F1 |")
    L.append("|---|---|---|---|")
    L.append(f"| Platform (P) | {rp:.3f} | {pp:.3f} | {f1(pp, rp):.3f} |")
    L.append(f"| B1 manual top 10 | {rb:.3f} | {pb:.3f} | {f1(pb, rb):.3f} |\n")
    impl = [r for r in rows if r["implemented"]]
    other = [r for r in rows if not r["implemented"]]
    L.append(f"Recall on defects of implemented checks: platform {sum(r['platform'] for r in impl)}/{len(impl)}, "
             f"B1 {sum(r['b1'] for r in impl)}/{len(impl)}. On C12/C13 (no own check, found as FULL_SCAN without "
             f"a suggestion): platform {sum(r['platform'] for r in other)}/{len(other)}, "
             f"B1 {sum(r['b1'] for r in other)}/{len(other)}.\n")
    inj = [r for r in rows if r["origin"] == "injected"]
    nat = [r for r in rows if r["origin"] == "natural"]
    L.append(f"Injected: platform {sum(r['platform'] for r in inj)}/{len(inj)}, B1 {sum(r['b1'] for r in inj)}/"
             f"{len(inj)}. Natural: platform {sum(r['platform'] for r in nat)}/{len(nat)}, B1 "
             f"{sum(r['b1'] for r in nat)}/{len(nat)}.\n")
    L.append("| Check | Defects | Platform | B1 |")
    L.append("|---|---|---|---|")
    for c in sorted({r["check"] for r in rows}, key=lambda c: int(c[1:])):
        rc = [r for r in rows if r["check"] == c]
        L.append(f"| {c} | {len(rc)} | {sum(r['platform'] for r in rc)} | {sum(r['b1'] for r in rc)} |")
    L.append("")

    if sv:
        L.append("## Experiments 2 and 3: verification of every suggestion (KPI2, KPI3)\n")
        L.append("| App | # | Kind | Change | Exp. 2 verdict | Ratio (95% CI) | Before / after median ms | "
                 "Baseline CV | Exp. 3 verdict | Exp. 3 ratio (95% CI) | Exp. 3 class |")
        L.append("|---|---|---|---|---|---|---|---|---|---|---|")
        for s in sv:
            L.append(f"| {NAMES[s['app']]} | {s['suggestion']} | {s['kind']} | `{s['change']}` | {s['exp2_verdict']} | "
                     f"{fmt(s['exp2_ratio'])} ({fmt(s['exp2_lo'])}-{fmt(s['exp2_hi'])}) | "
                     f"{fmt(s['before_ms'], 1)} / {fmt(s['after_ms'], 1)} | {fmt(s['exp2_cv'] and 100 * s['exp2_cv'], 1)}% | "
                     f"{s['exp3_verdict']} | {fmt(s['exp3_ratio'])} ({fmt(s['exp3_lo'])}-{fmt(s['exp3_hi'])}) | "
                     f"{classify(s['exp3_lo'], s['exp3_hi'])} |")
        L.append("")
        accepted = [s for s in sv if s["exp2_verdict"] == "IMPROVES"]
        measured = [s for s in sv if s["exp2_ratio"] is not None]

        def speedups(group):
            return [1 / s["exp2_ratio"] for s in group if s["exp2_ratio"]]

        sp_p, sp_b = speedups(accepted), speedups(measured)
        L.append("| Group | Suggestions | Measured | Median speedup (1/ratio) | Range | Exp. 3: faster | "
                 "no clear effect | harmful | no measurement |")
        L.append("|---|---|---|---|---|---|---|---|---|")
        for name, g, sp in [("P: accepted by the gate (IMPROVES)", accepted, sp_p),
                            ("B2: every suggestion, no gate", sv, sp_b)]:
            cls = [classify(s["exp3_lo"], s["exp3_hi"]) for s in g]
            med = f"{statistics.median(sp):.2f}x" if sp else "-"
            rng = f"{min(sp):.2f}x-{max(sp):.2f}x" if sp else "-"
            n = len(g)
            L.append(f"| {name} | {n} | {len(sp)} | {med} | {rng} | {pct(cls.count('faster'), n)} | "
                     f"{pct(cls.count('no clear effect'), n)} | {pct(cls.count('harmful'), n)} | "
                     f"{pct(cls.count('no measurement'), n)} |")
        L.append("")
        verdicts = {}
        for s in sv:
            verdicts[s["exp2_verdict"]] = verdicts.get(s["exp2_verdict"], 0) + 1
        L.append("Exp. 2 verdicts: " + ", ".join(f"{k} {v}" for k, v in sorted(verdicts.items())) + ".\n")
        agree = sum(1 for s in sv if s["exp2_verdict"] == "IMPROVES" and classify(s["exp3_lo"], s["exp3_hi"]) == "faster")
        L.append(f"Accepted suggestions whose independent replay was again faster (interval below 0.95): "
                 f"{agree}/{len(accepted)}.\n")

        pairs = repeatability()
        L.append("## Repeatability: first verdict of Exp. 2 against Exp. 3 (20 runs each)\n")
        L.append("| Rule, applied to the same runs | Same verdict | IMPROVES in Exp. 2, again IMPROVES in Exp. 3 | "
                 "Differs |")
        L.append("|---|---|---|---|")
        for name, rule in [("ADR 0070 (clear effect decided on a noisy baseline)", "0070"), ("ADR 0006", "0006"),
                           ("ADR 0074 (interval against the neutral zone, no CV gate)", "0074")]:
            v = [(a, i, verdict(x, rule), verdict(y, rule)) for a, i, x, y in pairs]
            imp = [t for t in v if t[2] == "IMPROVES"]
            differs = ", ".join(f"{NAMES[a]} #{i}: {x} / {y}" for a, i, x, y in v if x != y) or "-"
            L.append(f"| {name} | {sum(x == y for _, _, x, y in v)}/{len(v)} | "
                     f"{sum(t[3] == 'IMPROVES' for t in imp)}/{len(imp)} | {differs} |")
        L.append("")

    figures(rows, per_app, sv)
    with open(os.path.join(ROOT, "results", "summary.md"), "w") as f:
        f.write("\n".join(L) + "\n")
    print("\n".join(L))


if __name__ == "__main__":
    sys.exit(main())
