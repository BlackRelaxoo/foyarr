"""Prints the results of compare.sh as a table: one line per version, test and metric."""
import collections, glob, json, os, statistics, sys

runs = collections.defaultdict(list)  # (test, metric, version) -> every single value
for path in sorted(glob.glob(os.path.join(sys.argv[1], "*", "**", "*benchmarkData.json"), recursive=True)):
    version = os.path.relpath(path, sys.argv[1]).split(os.sep)[0].rsplit("-", 1)[0]
    for test in json.load(open(path))["benchmarks"]:
        for metric, data in test.get("metrics", {}).items():
            runs[test["name"], metric, version] += data["runs"]
        for metric, data in test.get("sampledMetrics", {}).items():
            runs[test["name"], metric, version] += [value for run in data["runs"] for value in run]


def at(values, share):
    return sorted(values)[min(len(values) - 1, int(len(values) * share))]


print(f"{'test':32} {'metric':24} {'version':10} {'n':>6} {'median':>8} {'P90':>8} {'P95':>8} {'P99':>8} {'late':>7}")
for (test, metric, version), values in sorted(runs.items()):
    late = f"{100 * sum(v > 0 for v in values) / len(values):6.1f}%" if metric == "frameOverrunMs" else ""
    print(f"{test:32} {metric:24} {version:10} {len(values):6} {statistics.median(values):8.1f} {at(values, .9):8.1f} {at(values, .95):8.1f} {at(values, .99):8.1f} {late:>7}")

# Start times one by one, in the order they were taken: a slow first start after the sign-in and a
# slow moment of the machine look different.
for (test, metric, version), values in sorted(runs.items()):
    if metric in ("timeToInitialDisplayMs", "untilPicturesMs"):
        print(f"{test} {metric} {version}: {' '.join(f'{value / 1000:.1f}' for value in values)}")
