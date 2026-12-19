#!/usr/bin/env python3
"""Durchsatzmessungen mit eigenem Client/Server hinter dem ChannelProxy.

Aufruf aus dem Projektverzeichnis (nach ./make.sh):
    python3 experiments/measure.py ARBEITSVERZEICHNIS [delay] [asymmetry] [loss]
Schreibt throughput-delay.csv, throughput-asymmetry.csv (50 KiB, dynamischer
Timeout) und throughput-loss.csv (10 KiB, fester 1-s-Timeout) nach experiments/.
Ohne Auswahl werden alle Experimente gemessen. Jeder Messpunkt wird RUNS-mal gemessen.
"""
import csv, os, re, subprocess, sys, time

RUNS = 3
WINDOW = 10                      # GBN-Fenster
SERVER_PORT, PROXY_PORT = 3400, 3341
PROJECT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BIN = os.path.join(PROJECT, "bin")
JAVA = ["java", "-Duser.language=en", "-Duser.country=US", "-cp", BIN]
WORK = os.path.abspath(sys.argv[1])
SRV, CLI = os.path.join(WORK, "srv"), os.path.join(WORK, "cli")


def start(args, cwd):
    return subprocess.Popen(JAVA + args, cwd=cwd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def transfer(file, window, loss_cs, loss_sc, delay, options):
    """Eine Übertragung über einen frisch gestarteten Proxy. Ergebnis: (Zeit s, Wiederholungen) oder None."""
    proxy = start(["utils.ChannelProxy", str(PROXY_PORT), str(loss_cs), str(loss_sc), str(delay),
                   "127.0.0.1", str(SERVER_PORT)], CLI)
    time.sleep(0.5)
    try:
        out = subprocess.run(JAVA + ["FileCopy", "client", "127.0.0.1", str(PROXY_PORT), file, str(window)] + options,
                             cwd=CLI, capture_output=True, text=True, timeout=600).stdout
        m = re.search(r"Bytes in ([\d.]+) s .*Wiederholungen: (\d+)", out)
        ok = m and "CRC OK" in out
        return (float(m.group(1)), int(m.group(2))) if ok else None
    except subprocess.TimeoutExpired:
        return None
    finally:
        proxy.kill()
        proxy.wait()
        for f in os.listdir(SRV):
            if not f.startswith("log"):
                os.remove(os.path.join(SRV, f))


def measure(writer, size, loss_cs, loss_sc, delay, extra, options):
    file = f"test{size}.bin"
    for proto, window in (("SW", 1), ("GBN", WINDOW)):
        for run in range(1, RUNS + 1):
            r = transfer(file, window, loss_cs, loss_sc, delay, options)
            row = extra + [size, proto, window, run, int(r is not None),
                           f"{r[0]:.3f}" if r else "", f"{size / r[0] / 1024:.2f}" if r else "",
                           r[1] if r else ""]
            writer.writerow(row)
            print(*row, flush=True)


def experiment(name, header, points, size, options=[]):
    if len(sys.argv) > 2 and name.split("-")[1].split(".")[0] not in sys.argv[2:]:
        return
    with open(os.path.join(PROJECT, "experiments", name), "w", newline="") as f:
        w = csv.writer(f)
        w.writerow(header + ["file_bytes", "protocol", "window", "run", "success",
                             "transfer_time_s", "throughput_KiB_s", "retransmissions"])
        for loss_cs, loss_sc, delay, extra in points:
            measure(w, size, loss_cs, loss_sc, delay, extra, options)


os.makedirs(SRV, exist_ok=True)
os.makedirs(CLI, exist_ok=True)
for size in (51200, 10240):
    with open(os.path.join(CLI, f"test{size}.bin"), "wb") as f:
        f.write(os.urandom(size))
server = start(["FileCopy", "server", str(SERVER_PORT)], SRV)
time.sleep(1)
try:
    experiment("throughput-delay.csv", ["delay_ms"],
               [(0, 0, d, [d]) for d in range(0, 101, 10)], 51200)
    experiment("throughput-asymmetry.csv", ["loss_client_to_server", "loss_server_to_client", "delay_ms"],
               [(0.1, 0, 10, [0.1, 0, 10]), (0, 0.1, 10, [0, 0.1, 10])], 51200)
    experiment("throughput-loss.csv", ["loss_each_direction", "delay_ms"],
               [(p / 100, p / 100, 10, [p / 100, 10]) for p in range(0, 51, 10)], 10240, ["--fixed-timeout"])
finally:
    server.kill()
