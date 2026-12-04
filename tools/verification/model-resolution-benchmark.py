#!/usr/bin/env python3
"""Measure installed JVM compiler distributions in fresh processes."""
import argparse
import hashlib
import http.server
import json
import os
from pathlib import Path
import re
import shutil
import statistics
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET

ARP = "SO_ARP_SEin_Konfiguration_20250115.ili"
ARP_ERRORS = ((73, "Thema"), (84, "Gruppe"), (92, "Gemeinde"),
              (115, "Gemeinde"), (121, "Gruppe"), (127, "Objektinfo"), (131, "Thema"))
ARP_CODE = "ILI-SEM-0010"
VERBOSE_VARIANTS = {"B3v": "B3", "B7v": "B7", "replayv": "replay"}
DIAGNOSTIC_VARIANTS = {"B4context": "B4", "B4json": "B4"}
ARP_CACHE_FILES = (
    "models.interlis.ch/ilimodels.xml",
    "models.interlis.ch/ilisite.xml",
    "models.interlis.ch/refhb23/CoordSys.ili",
    "models.interlis.ch/refhb23/Text.ili",
    "models.interlis.ch/refhb23/Units-20120220.ili",
    "models.geo.admin.ch/ilimodels.xml",
    "models.geo.admin.ch/CH/CHBase_Part1_GEOMETRY_V1.ili",
)


def model(name, body="", version="2.3"):
    return f'INTERLIS {version};\nMODEL {name} AT "https://example.org" VERSION "1" =\n{body}\nEND {name}.\n'


def inputs(work, arp):
    cases = {}
    for name in ("B1", "B2", "B3", "B5", "B6", "B7"):
        (work / name).mkdir()
        cases[name] = work / name / "Root.ili"
    cases["B1"].write_text(model("Root"))
    for case in ("B2", "B6"):
        cases[case].write_text(model("Root", "IMPORTS Branch, Leaf;"))
        cases[case].with_name("branch-models.ili").write_text(model("Branch", "IMPORTS Base;")
            + model("Another").split("\n", 1)[1])
        cases[case].with_name("leaf-file.ili").write_text(model("Leaf", "IMPORTS Base;"))
        cases[case].with_name("base-file.ili").write_text(model("Base"))
    for number in range(110):
        member_type = "TEXT*80" if number < 108 else "UndefinedType"
        body = "\n".join(f"CLASS C{n} =\n"
                + "\n".join(f"  field{a}: {member_type};" for a in range(15))
                + f"\nEND C{n};" for n in range(25))
        if number == 109:
            body += "\nCLASS Broken = attribute : ; END Broken;"
        (work / "B6" / f"Unrelated{number}.ili").write_text(
            model(f"Unrelated{number}", f"TOPIC Records =\n{body}\nEND Records;"))
    for case in ("B3", "B7"):
        cases[case].write_text(model("Root", "IMPORTS RemoteBranch;"))
    shutil.copytree(arp, work / "B4")
    cases["B4"] = work / "B4" / ARP
    cases["B5"] = work / "B5" / ARP
    shutil.copyfile(cases["B4"], cases["B5"])
    cases["B4v"] = cases["B4"]
    for case in ("pin", "offline", "replay"):
        cases[case] = cases["B3"]
    for variant, case in (VERBOSE_VARIANTS | DIAGNOSTIC_VARIANTS).items():
        cases[variant] = cases[case]
    return cases


def arp_caches(work, modern, reference):
    target = work / "arp-modern"
    shutil.copytree(modern, target)
    legacy = work / "arp-reference"
    legacy.mkdir()
    matches = set()
    for receipt in (target / "by-url").rglob(".current.xml"):
        metadata = ET.parse(receipt).getroot()
        digest = metadata.attrib["sha256"]
        location = metadata.attrib["source-key"].split("/", 1)[1]
        match = next((name for name in ARP_CACHE_FILES if name == re.sub(
            r"~([a-z])", lambda m: m[1].upper(), location)), None)
        if match is None:
            continue
        content = (reference / match).read_bytes()
        if hashlib.sha256(content).hexdigest() != digest or (target / digest).read_bytes() != content:
            raise ValueError(f"ARP cache mismatch for {match}")
        output = legacy / match
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_bytes(content)
        if len(output.relative_to(legacy).parts) > 2:
            # ili2c 5.6.8 appends the relative path to its derived cache parent.
            nested = output.parent / Path(*output.relative_to(legacy).parts[1:])
            nested.parent.mkdir(parents=True, exist_ok=True)
            nested.write_bytes(content)
        # Keep copied receipts fresh. The input caches are left intact.
        metadata.set("downloaded-at", time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()))
        ET.ElementTree(metadata).write(receipt, encoding="unicode")
        matches.add(match)
    if matches != set(ARP_CACHE_FILES):
        raise ValueError(f"Missing ARP cache content {set(ARP_CACHE_FILES) - matches}")
    return target, legacy


def repository():
    branch = model("RemoteBranch", "IMPORTS RemoteBase;").encode()
    base = model("RemoteBase").encode()
    xml = '<TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">' \
          '<HEADERSECTION SENDER="benchmark" VERSION="2.3"><MODELS>' \
          '<MODEL NAME="IliRepository09" VERSION="2012-02-20" URI="mailto:ce@eisenhutinformatik.ch"/>' \
          '</MODELS></HEADERSECTION><DATASECTION><IliRepository09.RepositoryIndex BID="b1">'
    for number, (name, data) in enumerate((("RemoteBranch", branch), ("RemoteBase", base)), 1):
        dependency = ("<dependsOnModel><IliRepository09.ModelName_><value>RemoteBase</value>"
                      "</IliRepository09.ModelName_></dependsOnModel>") if number == 1 else ""
        xml += f'<IliRepository09.RepositoryIndex.ModelMetadata TID="{number}"><Name>{name}</Name>' \
               f'<SchemaLanguage>ili2_3</SchemaLanguage><File>{name}.ili</File><Version>1</Version>' \
               f'{dependency}<md5>{hashlib.md5(data).hexdigest()}</md5></IliRepository09.RepositoryIndex.ModelMetadata>'
    xml += '</IliRepository09.RepositoryIndex></DATASECTION></TRANSFER>'
    return {"/ilimodels.xml": xml.encode(), "/RemoteBranch.ili": branch, "/RemoteBase.ili": base}


def run(command, env, output):
    # Both launchers write to the same kind of file. Keep time(1) output separate.
    if sys.platform == "darwin":
        timer = ["/usr/bin/time", "-l", "-p"]
        pattern = r"real\s+(\S+)\s+user\s+(\S+)\s+sys\s+(\S+)\s+(\d+)\s+maximum resident set size"
        rss_multiplier = 1
    else:
        timer = ["/usr/bin/time", "-f", "%e %U %S %M"]
        pattern = r"(\d+\.\d+) (\d+\.\d+) (\d+\.\d+) (\d+)\s*$"
        rss_multiplier = 1024
    start = time.perf_counter()
    result = subprocess.run(timer + ["/bin/sh", "-c",
                                     'log=$1; shift; exec "$@" >"$log.stdout" 2>"$log"',
                                     "benchmark", str(output), *command], env=env,
                            capture_output=True, text=True, timeout=120)
    elapsed = time.perf_counter() - start
    measured = re.search(pattern, result.stderr)
    if not measured:
        raise ValueError(f"time output for {command}: {result.stderr}")
    return {"seconds": elapsed, "user": float(measured[2]), "system": float(measured[3]),
            "peakRssBytes": int(measured[4]) * rss_multiplier, "exit": result.returncode}


def arp_messages():
    return [f"{line}:5: The local type name '{name}' conflicts with a name in the enclosing namespace."
            for line, name in ARP_ERRORS]


def check_arp_json(payload, source):
    response = json.loads(payload)
    diagnostics = response["diagnostics"]
    utf16 = source.read_bytes().decode("utf-8").encode("utf-16-le")
    positions = []
    for diagnostic in diagnostics:
        span = diagnostic["range"]
        if (diagnostic["code"] != ARP_CODE or diagnostic["severity"] != "ERROR"
                or span["source"] != source.as_uri() or not 0 <= span["startOffset"] < span["endOffset"] <= len(utf16) // 2):
            raise ValueError(f"Unexpected structured ARP diagnostic: {diagnostic}")
        prefix = utf16[:span["startOffset"] * 2].decode("utf-16-le").replace("\r\n", "\n").replace("\r", "\n")
        line = prefix.count("\n") + 1
        column = len(prefix.rsplit("\n", 1)[-1].encode("utf-16-le")) // 2 + 1
        positions.append(f"{line}:{column}: {diagnostic['message']}")
    if positions != arp_messages():
        raise ValueError(f"Unexpected structured ARP diagnostics: {positions}")
    return response


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("java", "reference", "baseline", "current", "arp", "arp-modern", "arp-reference", "out"):
        parser.add_argument("--" + name, type=lambda value: Path(value).expanduser().resolve(),
                            required=name != "current")
    parser.add_argument("--warmups", type=int, default=3)
    parser.add_argument("--runs", type=int, default=10)
    parser.add_argument("--no-reference", action="store_true", help="Measure only the interlis-compiler launchers.")
    special_cases = {"pin", "offline", "replay"}
    order = ("B1", "B2", "B3", "B4", "B4v", "B5", "B6", "B7", "pin", "offline", "replay",
             *VERBOSE_VARIANTS, *DIAGNOSTIC_VARIANTS)
    parser.add_argument("--cases", nargs="+", choices=order)
    args = parser.parse_args()
    if args.runs < 1 or args.warmups < 0:
        parser.error("require at least one measured run and a nonnegative warmup count")
    selected = set(args.cases or order)
    if selected & (special_cases | {"B3v", "replayv"}) and args.warmups < 1:
        parser.error("warm HTTP, pin, offline, and replay require at least one warmup")
    work = args.out
    work.mkdir(parents=True)
    cases = inputs(work, args.arp)
    modern, legacy = arp_caches(work, args.arp_modern, args.arp_reference)
    content = repository()
    requests = []

    class Handler(http.server.BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def do_CONNECT(self):
            requests.append(("CONNECT", self.path))
            self.send_error(502)

        def do_GET(self):
            requests.append(("GET", self.path))
            data = content.get(self.path)
            self.send_response(200 if data else 404)
            self.end_headers()
            if data:
                self.wfile.write(data)

    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server, \
            (work / "runs.jsonl").open("w", buffering=1) as raw:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        port = str(server.server_port)
        url = f"http://127.0.0.1:{port}/"
        proxy = ["--proxy", "127.0.0.1", "--proxyPort", port]
        compilers = {"baseline": args.baseline}
        if not args.no_reference:
            compilers["ili2c"] = args.reference
        if args.current:
            compilers["current"] = args.current
        for name in compilers:
            (work / name).mkdir()

        def measure(case, compiler, trial, warmup):
            scenario = (VERBOSE_VARIANTS | DIAGNOSTIC_VARIANTS).get(case, case)
            cache = work / compiler / ("cold" if scenario == "B7" else "warm")
            if scenario == "B7" and cache.exists():
                shutil.rmtree(cache)
            env = {k: v for k, v in os.environ.items()
                   if k not in {"JAVA_OPTS", "JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS",
                                "INTERLIS_COMPILER_OPTS", "ILI_CACHE_FILENAME"}}
            env.update(JAVA_HOME=str(args.java.parent.parent))
            input_file = str(cases[case])
            is_arp = case.startswith(("B4", "B5"))
            repository_case = scenario in {"B3", "B7", "pin", "offline", "replay"}
            if compiler == "ili2c":
                env["ILI_CACHE"] = str(legacy if is_arp else cache)
                modeldir = "%ILI_DIR"
                if repository_case:
                    modeldir += ";" + url
                elif is_arp:
                    modeldir += ";https://models.interlis.ch/"
                command = [str(args.java), "-jar", str(compilers[compiler]), "--modeldir", modeldir]
                if not repository_case:
                    command += proxy
                if case == "B4v":
                    command += ["--trace"]
            else:
                command = [str(compilers[compiler]), "check", "--cache", str(modern if is_arp else cache)]
                if repository_case:
                    command += ["--repository", url, "--no-proxy"]
                else:
                    command += proxy
                if case == "B4v" or case in VERBOSE_VARIANTS:
                    command += ["--verbose"]
                if case == "B4context":
                    command += ["--diagnostic-context"]
                if case == "B4json":
                    command += ["--json"]
                lock = cache.parent / "closure.xml"
                if case == "B3" and trial == 1:
                    command += ["--write-lock", str(lock)]
                if case == "pin":
                    command += ["--model-pin", "RemoteBranch", "1", url + "RemoteBranch.ili",
                                hashlib.sha256(content["/RemoteBranch.ili"]).hexdigest()]
                if scenario in {"offline", "replay"}:
                    command += ["--offline"]
                if scenario == "replay":
                    command += ["--read-lock", str(lock)]
            command.append(input_file)
            pos = len(requests)
            log = work / compiler / f"{case}-{'warmup' if warmup else 'run'}-{trial}.log"
            result = run(command, env, log)
            row = dict(case=case, compiler=compiler, trial=trial, warmup=warmup,
                       command=command, javaHome=env["JAVA_HOME"], http=requests[pos:], **result)
            stderr = log.read_text()
            stdout = log.with_suffix(".log.stdout").read_text()
            row["stderrBytes"] = log.stat().st_size
            row["infoLines"] = sum(line.startswith(("INFO ", "Info: ")) for line in stderr.splitlines())
            errors = [line for line in stderr.splitlines() if line.startswith(("ERROR ", "Error: "))]
            diagnostics = [line.split(ARP, 1)[1].removeprefix(">").removeprefix(":").removesuffix(f" [{ARP_CODE}]")
                           for line in errors if ARP + ">:" in line or ARP + ":" in line]
            if diagnostics:
                row["diagnostics"] = diagnostics
            raw.write(json.dumps(row) + "\n")
            if scenario == "B7":
                if sorted(row["http"]) != sorted(("GET", path) for path in content):
                    raise ValueError(f"Unexpected cold-cache HTTP requests: {row}")
            elif not (case == "B3" and trial == 1) and row["http"]:
                raise ValueError(f"Warm command accessed network: {row}")
            expected = 1 if is_arp and compiler != "ili2c" else 0
            if row["exit"] != expected:
                raise ValueError(f"Unexpected exit: {row}\n{stdout}{stderr}")
            if compiler == "ili2c" and "compiler run done" not in stdout + stderr:
                raise ValueError(f"Incomplete ili2c run: {row}\n{stdout}{stderr}")
            if expected == 0 and errors:
                raise ValueError(f"Successful run emitted errors: {row}")
            if expected == 1 and case != "B4json":
                footers = sum(line.startswith(("ERROR ...compiler run failed ", "ERROR Compiler run failed. ", "Error: ...compiler run failed "))
                              for line in errors)
                if diagnostics != arp_messages() or len(errors) != len(diagnostics) + footers:
                    raise ValueError(f"Unexpected ARP diagnostics: {row}\n{stderr}")
            if case == "B4json":
                check_arp_json(stdout, cases[case])
                if stderr:
                    raise ValueError(f"ARP JSON run emitted stderr: {stderr}")
            return row

        text_controls = {}
        for case in order:
            if case == "B3" and case not in selected and selected & (special_cases | {"B3v", "replayv"}):
                for compiler in compilers:
                    measure(case, compiler, 1, True)
                continue
            if case not in selected:
                continue
            input_file = cases[case]
            names = [name for name in compilers if name != "ili2c" or case in
                     {"B1", "B2", "B3", "B4", "B4v", "B5", "B6", "B7"}]
            print(f"{case} {input_file}", flush=True)
            rows = {name: [] for name in names}
            for index in range(args.warmups + args.runs):
                warmup = index < args.warmups
                pair = [name for name in names if name != "ili2c"]
                if index % 2:
                    pair.reverse()
                sequence = pair + (["ili2c"] if "ili2c" in names else [])
                for compiler in sequence:
                    row = measure(case, compiler, index + 1, warmup)
                    if case.startswith(("B4", "B5")) and row["exit"] == 1:
                        text_controls.setdefault((input_file, compiler), row["command"])
                    if not warmup:
                        rows[compiler].append(row)
            for compiler, values in rows.items():
                times = sorted(row["seconds"] for row in values)
                if times:
                    print(f"  {compiler:8} median={statistics.median(times):.3f} "
                          f"min={times[0]:.3f} max={times[-1]:.3f} "
                          f"p90={times[(9 * len(times) + 9) // 10 - 1]:.3f} "
                          f"cpu={statistics.median(row['user'] + row['system'] for row in values):.3f} "
                          f"peak-MiB={max(row['peakRssBytes'] for row in values) / 2**20:.1f} "
                          f"exits={sorted({row['exit'] for row in values})}", flush=True)
        # Keep machine validation separate from the measured text process.
        controls = {}
        for (source, compiler), command in text_controls.items():
            command = [arg for arg in command[:-1] if arg not in {"--verbose", "--diagnostic-context", "--json"}]
            env = dict(os.environ, JAVA_HOME=str(args.java.parent.parent))
            for key in ("JAVA_OPTS", "JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "INTERLIS_COMPILER_OPTS"):
                env.pop(key, None)
            pos = len(requests)
            checked = subprocess.run([*command, "--json", str(source)], env=env,
                                     capture_output=True, text=True, timeout=120)
            if checked.returncode != 1 or checked.stderr or requests[pos:]:
                raise ValueError(f"Unexpected ARP JSON control result: {checked}")
            payload = check_arp_json(checked.stdout, source)
            (work / compiler / f"arp-{source.parent.name}.json").write_text(checked.stdout)
            if source in controls and payload != controls[source]:
                raise ValueError(f"Structured ARP response changed: {source}")
            controls[source] = payload
        server.shutdown()


if __name__ == "__main__":
    main()
