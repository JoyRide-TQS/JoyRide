"""Imitation of Xray Cloud and Jira for the tests of import-to-xray.ps1 (run-tests.ps1).

Only what the script uses, with synthetic data:
    POST /api/v2/authenticate                         -> a fake token
    POST /api/v2/graphql                              -> getTests (all, or "key in (...)"), and
                                                         getTestExecutions ("key = <key>": its number of Tests)
    POST /api/v2/import/feature                       -> creates Tests from the .feature sent
    POST /api/v2/import/execution/cucumber/multipart  -> records the results, returns a key
    GET  /rest/agile/1.0/board/<id>/sprint            -> one active sprint
    GET  /rest/agile/1.0/board/<id>/issue             -> one Test Execution
    POST /rest/agile/1.0/sprint/<id>/issue            -> records the move
Test control: POST /__reset (new state, JSON), GET /__state.

State: {"tests": [{"key", "summary", "stories": [...], "preconditions": [...]}],
        "preconditions": ["PRE-1"], "mode": "ok" | "fail" | "duplicate" | "down" | "lose" | "nokey",
        plus what was recorded}.
Modes: "fail" refuses to create Tests, "duplicate" creates each Test twice, "down" refuses the results
(HTTP 503), "lose" keeps one Test fewer than the results sent, "nokey" answers the results with no key.

Usage:
    python mock_xray.py serve <port>
    python mock_xray.py report <features dir> <cucumber.json to write>
"""
import json
import os
import re
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

STATE = {}
NEXT = {"n": 1000}


def reset(state):
    STATE.clear()
    STATE.update({"tests": [], "preconditions": [], "mode": "ok"})
    STATE.update(state)
    STATE.update({"feature_imports": [], "result_imports": [], "sprint_moves": [], "executions": {}})


def new_key(prefix="SCRUM"):
    NEXT["n"] += 1
    return f"{prefix}-{NEXT['n']}"


def parse_feature(text):
    """Feature tags, Background, and the name and tags of each scenario (one per Outline)."""
    feature_tags, scenarios, pending_tags = [], [], []
    has_background, precond_refs, seen_feature = False, [], False
    for line in text.splitlines():
        s = line.strip()
        if s.startswith("#@PRECOND_"):
            precond_refs.append(s[len("#@PRECOND_"):])
        elif s.startswith("@"):
            pending_tags += s.split()
        elif s.startswith("Feature:"):
            feature_tags, pending_tags, seen_feature = pending_tags, [], True
        elif s.startswith("Background:"):
            has_background, pending_tags = True, []
        else:
            m = re.match(r"(Scenario Outline|Scenario Template|Scenario|Example)\s*:\s*(.*)$", s)
            if m and seen_feature:
                scenarios.append({"name": m.group(2).strip(), "tags": feature_tags + pending_tags})
                pending_tags = []
    return feature_tags, has_background, precond_refs, scenarios


def multipart_files(body, content_type):
    boundary = content_type.split("boundary=")[1].strip().strip('"').encode()
    parts = {}
    for part in body.split(b"--" + boundary):
        if b"\r\n\r\n" not in part:
            continue
        head, data = part.split(b"\r\n\r\n", 1)
        m = re.search(rb'name="([^"]+)"', head)
        if m:
            parts[m.group(1).decode()] = data.rsplit(b"\r\n", 1)[0].decode("utf-8")
    return parts


def import_feature(text):
    _, has_background, refs, scenarios = parse_feature(text)
    STATE["feature_imports"].append(text)
    if STATE["mode"] == "fail":
        return 500, "Internal error"
    unknown = [r for r in refs if r not in STATE["preconditions"]]
    if unknown:
        return 200, {
            "errors": [f"Precondition with key {unknown[0]} was not found!"],
            "updatedOrCreatedTests": [],
            "updatedOrCreatedPreconditions": [],
        }
    preconds = []
    if has_background:
        if refs:
            preconds = refs
        else:
            pre = new_key("PRE")
            STATE["preconditions"].append(pre)
            preconds = [pre]
    created = []
    copies = 2 if STATE["mode"] == "duplicate" else 1
    for sc in scenarios:
        stories = [t[1:] for t in sc["tags"] if re.fullmatch(r"@SCRUM-\d+", t)]
        for _ in range(copies):
            key = new_key()
            test = {"key": key, "summary": sc["name"], "stories": stories, "preconditions": list(preconds)}
            STATE["tests"].append(test)
            created.append({"id": key, "key": key, "self": ""})
    return 200, {
        "errors": [],
        "updatedOrCreatedTests": created,
        "updatedOrCreatedPreconditions": [{"id": p, "key": p, "self": ""} for p in preconds],
    }


def execution_test_count(results):
    """Distinct Tests of an imported Cucumber report (one per @TEST_ tag), as Xray counts them."""
    keys = {t["name"] for f in results for e in f.get("elements", []) for t in e.get("tags", [])
            if t["name"].startswith("@TEST_")}
    return len(keys) - (1 if STATE["mode"] == "lose" and keys else 0)


def graphql(query):
    if "getTestExecutions" in query:
        key = re.search(r'key = ([A-Z]+-\d+)', query).group(1)
        found = [{"tests": {"total": STATE["executions"][key]}}] if key in STATE["executions"] else []
        return {"data": {"getTestExecutions": {"total": len(found), "results": found}}}
    tests = STATE["tests"]
    m = re.search(r'key in \(([^)]*)\)', query)
    if m:
        keys = [k.strip() for k in m.group(1).split(",")]
        tests = [t for t in tests if t["key"] in keys]
    start = int((re.search(r"start:\s*(\d+)", query) or [0, 0])[1])
    page = tests[start:start + 100]
    results = [{
        "testType": {"name": "Cucumber"},
        "jira": {
            "key": t["key"],
            "summary": t["summary"],
            "issuelinks": [{"outwardIssue": {"key": s}} for s in t["stories"]],
        },
        "preconditions": {"results": [{"jira": {"key": p}} for p in t["preconditions"]]},
    } for t in page]
    return {"data": {"getTests": {"total": len(tests), "start": start, "limit": 100, "results": results}}}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def send(self, status, payload):
        body = payload if isinstance(payload, str) else json.dumps(payload)
        data = body.encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def body(self):
        return self.rfile.read(int(self.headers.get("Content-Length", 0)))

    def do_GET(self):
        if self.path == "/__state":
            return self.send(200, STATE)
        if re.match(r"/rest/agile/1.0/board/\d+/sprint", self.path):
            return self.send(200, {"values": [{"id": 4, "name": "Sprint de teste"}]})
        if re.match(r"/rest/agile/1.0/board/\d+/issue", self.path):
            return self.send(200, {"issues": [{"key": "SCRUM-1"}]})
        self.send(404, {"error": self.path})

    def do_POST(self):
        raw = self.body()
        path = self.path.split("?")[0]
        if path == "/__reset":
            reset(json.loads(raw or b"{}"))
            return self.send(200, {})
        if not path.startswith("/__") and path.startswith("/api/") and path != "/api/v2/authenticate":
            if self.headers.get("Authorization") != "Bearer fake-token":
                return self.send(401, {"error": "unauthorized"})
        if path == "/api/v2/authenticate":
            return self.send(200, '"fake-token"')
        if path == "/api/v2/graphql":
            return self.send(200, graphql(json.loads(raw)["query"]))
        if path == "/api/v2/import/feature":
            status, payload = import_feature(multipart_files(raw, self.headers["Content-Type"])["file"])
            return self.send(status, payload)
        if path == "/api/v2/import/execution/cucumber/multipart":
            files = multipart_files(raw, self.headers["Content-Type"])
            if STATE["mode"] == "down":
                return self.send(503, "Service Unavailable")
            results = json.loads(files["results"])
            STATE["result_imports"].append(results)
            if STATE["mode"] == "nokey":
                return self.send(200, {"id": "1"})
            STATE["executions"]["SCRUM-999"] = execution_test_count(results)
            return self.send(200, {"id": "1", "key": "SCRUM-999", "self": ""})
        m = re.match(r"/rest/agile/1.0/sprint/(\d+)/issue", path)
        if m:
            STATE["sprint_moves"].append(json.loads(raw)["issues"])
            return self.send(204, "")
        self.send(404, {"error": path})


def write_report(features_dir, out):
    """A cucumber.json like Cucumber JVM's: the Background before every scenario, one element per
    Examples row of an Outline (its line, and the name with the <parameters> replaced)."""
    report = []
    for root, _, files in os.walk(features_dir):
        for name in sorted(files):
            if not name.endswith(".feature"):
                continue
            path = os.path.join(root, name)
            rel = os.path.relpath(path, features_dir).replace(os.sep, "/")
            lines = open(path, encoding="utf-8").read().splitlines()
            feature_tags, pending, background, elements = [], [], None, []
            current, header = None, None
            for i, line in enumerate(lines, 1):
                s = line.strip()
                if s.startswith("@"):
                    pending += s.split()
                elif s.startswith("Feature:"):
                    feature_tags, pending = pending, []
                elif s.startswith("Background:"):
                    background, pending, current = {"type": "background", "name": "", "line": i, "steps": []}, [], None
                elif re.match(r"Scenario( Outline)?:", s):
                    outline = s.startswith("Scenario Outline")
                    sc_name = s.split(":", 1)[1].strip()
                    current = {"name": sc_name, "line": i, "outline": outline, "tags": feature_tags + pending}
                    pending, header = [], None
                    if not outline:
                        elements.append((current, None))
                elif s.startswith("|") and current and current["outline"]:
                    cells = [c.strip() for c in s.strip("|").split("|")]
                    if header is None:
                        header = cells
                    else:
                        name = current["name"]
                        for k, v in zip(header, cells):
                            name = name.replace(f"<{k}>", v)
                        elements.append((dict(current, name=name, line=i), None))
            out_elements = []
            for sc, _ in elements:
                if background:
                    out_elements.append(background)
                out_elements.append({
                    "type": "scenario",
                    "keyword": "Scenario",
                    "name": sc["name"],
                    "line": sc["line"],
                    "tags": [{"name": t, "line": 1} for t in sc["tags"]],
                    "steps": [{"name": "a step", "result": {"status": "passed"}}],
                })
            report.append({"uri": f"classpath:features/{rel}", "name": name, "elements": out_elements})
    with open(out, "w", encoding="utf-8") as f:
        json.dump(report, f)


if __name__ == "__main__":
    if sys.argv[1] == "serve":
        reset({})
        ThreadingHTTPServer(("127.0.0.1", int(sys.argv[2])), Handler).serve_forever()
    elif sys.argv[1] == "report":
        write_report(sys.argv[2], sys.argv[3])
