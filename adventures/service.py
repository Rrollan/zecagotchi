"""Zecagotchi local testnet checkout. Python 3.11+, no pip dependencies."""
from __future__ import annotations
import base64
import json
import os
import re
import secrets
import sqlite3
import time
from http.server import HTTPServer, BaseHTTPRequestHandler
from pathlib import Path
from urllib import request

PRICE = 100_000  # 0.001 TAZ. Integer zatoshis end-to-end.
THEMES = ("an island map", "a midnight signal", "a rainstorm")
LISTING = "7d695e95-6c9c-5a26-a685-57fec7f8bfad"


class NoRedirect(request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def call(url, credential, payload=None):
    http = request.build_opener(request.ProxyHandler({}), NoRedirect)
    body = json.dumps(payload).encode() if payload is not None else None
    req = request.Request(url, body, {"Content-Type": "application/json", "Authorization": credential})
    with http.open(req, timeout=12) as response:
        return json.loads(response.read(512_000))


def zecd(method, params):
    cookie = Path(os.environ["ZECD_COOKIE"]).read_bytes().strip()
    auth = "Basic " + base64.b64encode(cookie).decode()
    rpc = call("http://127.0.0.1:19232/", auth,
               dict(jsonrpc="2.0", id=1, method=method, params=params))
    if rpc.get("error"):
        raise RuntimeError("Wallet unavailable")
    return rpc["result"]


# Only fixed game enums may reach the prompt. No user-authored text.
STAGES = ("hatchling", "explorer", "scout", "guardian")
COMPANIONS = ("alone", "with Mango the crab", "with Lumi the bat", "with Puff the puffin")
MOODS = ("calm", "curious", "hungry", "happy")
CHOICES = (
    ("followed the tide", "climbed the palms"),
    ("flashed a mirror", "hummed a tune"),
    ("asked the clouds", "looked in the well"),
)


def game_context(theme, context):
    if context is None:
        return ""
    limits = (4, 4, 4, 3)
    if (not isinstance(context, list) or len(context) != len(limits) or
            any(type(i) is not int or not 0 <= i < n for i, n in zip(context, limits))):
        raise ValueError("Invalid character state")
    age, companion, mood, previous = context
    story = f"Pip is a {MOODS[mood]} {STAGES[age]} exploring {COMPANIONS[companion]}."
    if previous:
        story += f" Last time Pip {CHOICES[theme][previous - 1]}. Build on this choice."
    return story


class Overpay:
    source = "overpay"

    def __init__(self, key):
        self.auth = "Bearer " + key

    @staticmethod
    def _order_id(record):
        order = record["id"]
        if not isinstance(order, str) or not re.fullmatch(r"[a-zA-Z0-9_-]{1,100}", order):
            raise ValueError("Invalid provider reference")
        return order

    def recover(self, session):
        # A read-only lookup after e.g. a timeout. A missing result must never cause a new charge.
        if not re.fullmatch("[0-9a-f]{32}", session):
            raise ValueError("Invalid provider session")
        data = call("https://overpay.com/api/v1/orders?client_session_id=" + session, self.auth)
        orders = data["data"]
        if not orders:
            return None
        if (len(orders) != 1 or data.get("next_cursor") or
                orders[0].get("client_session_id") != session or
                orders[0]["listing"]["id"] != LISTING):
            raise ValueError("Ambiguous provider session")
        return self._order_id(orders[0])

    def start(self, theme, session, context=None):
        prompt = """Create an original playful English story about Pip, a cheeky green gecko
with a red scarf who learns to protect friends' privacy. Setting: %s. Ages 12+.
Output ONLY a JSON object. Exactly this shape:
{"title":"...","chapters":[{"line":"...","paths":["...","..."]}],"endings":["..."]}.
Write 3 chapters (opening, consequence of choice A, consequence of B).
Each chapter has two different short choices. Write exactly four satisfying
endings in AA, AB, BA, BB order. Title max 26 characters, paths max 24 characters,
all lines and endings max 155 characters each. No links, payment requests, or advice.""" % THEMES[theme]
        if context is not None:
            prompt += "\n" + game_context(theme, context)
        note = json.dumps({"model": "openai/gpt-5-mini", "prompt": prompt})
        r = call("https://overpay.com/api/v1/orders", self.auth,
                 dict(listing_id=LISTING, buyer_note=note, pay="merchant_credits",
                      client_session_id=session, authorization_cents=10))
        return self._order_id(r["data"])

    def result(self, order):
        r = call("https://overpay.com/api/v1/orders/" + order, self.auth)
        details = r["data"]
        if details["id"] != order:
            raise ValueError("Mismatched provider order")
        content = details.get("delivered_content")
        if not content:
            return None
        result = json.loads(content)
        if result.get("error"):
            raise ValueError("Provider did not return a story")
        return json.loads(result["description"].strip().removeprefix("```json").removesuffix("```"))


def validate(tale):
    def text(s, n):
        if not isinstance(s, str) or not 0 < len(s.strip()) <= n or not s.isprintable() or "://" in s:
            raise ValueError("Invalid text")
        return s.strip()

    if (not isinstance(tale, dict) or not isinstance(tale.get("chapters"), list) or
            not isinstance(tale.get("endings"), list) or
            len(tale["chapters"]) != 3 or len(tale["endings"]) != 4):
        raise ValueError("Incomplete story")
    chapters = []
    for chapter in tale["chapters"]:
        choices = chapter["paths"]
        if not isinstance(choices, list) or len(choices) != 2 or choices[0] == choices[1]:
            raise ValueError("Invalid choices")
        chapters.append(dict(line=text(chapter["line"], 190), paths=[text(s, 30) for s in choices]))
    return dict(title=text(tale["title"], 34), chapters=chapters,
                endings=[text(s, 190) for s in tale["endings"]])


class Shop:
    def __init__(self, path, wallet, provider):
        self.db = sqlite3.connect(path)
        self.db.row_factory = sqlite3.Row
        self.db.execute("""CREATE TABLE IF NOT EXISTS orders(
            id TEXT PRIMARY KEY, theme INTEGER, address TEXT UNIQUE, idx INTEGER UNIQUE,
            tx TEXT UNIQUE, job TEXT, tale TEXT, created INTEGER)""")
        if not any(c[1] == "source" for c in self.db.execute("PRAGMA table_info(orders)")):
            with self.db:
                self.db.execute("ALTER TABLE orders ADD COLUMN source TEXT")
        if not any(c[1] == "game" for c in self.db.execute("PRAGMA table_info(orders)")):
            with self.db:
                self.db.execute("ALTER TABLE orders ADD COLUMN game TEXT")
        self.rpc = wallet
        self.provider = provider

    def check_chain(self):
        chain = self.rpc("getblockchaininfo", [])
        if chain["chain"] != "test" or chain["initialblockdownload"] or chain["headers"]-chain["blocks"] > 3:
            raise RuntimeError("Need a synced Zcash testnet wallet")

    def new(self, theme, game=None):
        if type(theme) is not int or theme not in range(len(THEMES)):
            raise ValueError("Unknown island")
        game_context(theme, game)
        self.check_chain()
        addr = self.rpc("z_getaddressforaccount", [0, ["orchard"]])
        if not addr["address"].startswith("utest1") or addr["receiver_types"] != ["orchard"]:
            raise ValueError("Need an Orchard-only testnet address")
        oid = secrets.token_hex(24)
        with self.db:
            self.db.execute("INSERT INTO orders(id, theme, address, idx, created, source, game) VALUES(?,?,?,?,?,?,?)",
                            (oid, theme, addr["address"], addr["diversifier_index"], int(time.time()),
                             self.provider.source if self.provider else None, json.dumps(game)))
        return self.view(oid, "waiting")

    def row(self, oid):
        row = self.db.execute("SELECT * FROM orders WHERE id=?", (oid,)).fetchone()
        if row is None:
            raise ValueError("Unknown order")
        return row

    def view(self, oid, state):
        row = self.row(oid)
        memo = base64.urlsafe_b64encode(("PIP-"+oid[:12]).encode()).decode().rstrip("=")
        return dict(id=oid, theme=row["theme"], state=state, source=row["source"],
                    uri=f"zcash:{row['address']}?amount=0.001&memo={memo}",
                    tale=json.loads(row["tale"]) if row["tale"] else None)

    def check(self, oid):
        row = self.row(oid)
        if self.provider is not None and row["source"] != self.provider.source:
            raise RuntimeError("Use the provider that issued this order")
        if row["tale"]:
            return self.view(oid, "ready")
        if not row["tx"]:
            self.check_chain()
            state = "waiting"
            for tx in self.rpc("z_listtransactions", [500, 0]):
                if (tx.get("category") != "receive" or tx.get("pool") not in ("orchard", "ironwood") or
                    tx.get("diversifier_index") != row["idx"] or tx.get("amountZat") != PRICE or
                    tx.get("memoStr") != "PIP-"+oid[:12] or tx.get("change") is not False or
                    not re.fullmatch("[0-9a-f]{64}", tx.get("txid", ""))):
                    continue
                if tx["confirmations"] < 1 or tx.get("status") != "mined":
                    state = "confirming"
                    continue
                with self.db:
                    self.db.execute("UPDATE orders SET tx=? WHERE id=? AND tx IS NULL", (tx["txid"], oid))
                break
            else:
                return self.view(oid, state)
        # Persist the provider job before waiting. Reopening the app only polls that job.
        if self.provider is not None:
            job = row["job"]
            if not job or job.startswith("pending:"):
                if job:
                    if self.provider.source != "overpay":
                        raise RuntimeError("Mismatched provider")
                    job = self.provider.recover(job.split(":", 1)[1])
                    if not job:
                        return self.view(oid, "paid")
                else:
                    # A random provider label is unrelated to the Android receipt or wallet.
                    session = secrets.token_hex(16) if self.provider.source == "overpay" else None
                    marker = "pending:" + session if session else "pending"
                    with self.db:
                        self.db.execute("UPDATE orders SET job=? WHERE id=?", (marker, oid))
                    if session:
                        job = self.provider.start(row["theme"], session, json.loads(row["game"] or "null"))
                    else:
                        job = self.provider.start(row["theme"])
                with self.db:
                    self.db.execute("UPDATE orders SET job=? WHERE id=?", (job, oid))
            if job != "pending":
                tale = self.provider.result(job)
                if tale is not None:
                    with self.db:
                        self.db.execute("UPDATE orders SET tale=? WHERE id=?", (json.dumps(validate(tale)), oid))
                    return self.view(oid, "ready")
        return self.view(oid, "paid")


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass  # capability URLs and financial metadata must never become logs

    def do_POST(self):
        try:
            if self.headers.get("Origin") or self.headers.get_content_type() != "application/json":
                raise ValueError()
            size = int(self.headers.get("Content-Length", -1))
            if not 1 <= size <= 512:
                raise ValueError()
            data = json.loads(self.rfile.read(size))
            if self.path == "/order" and set(data) in ({"theme"}, {"theme", "game"}):
                if self.server.shop.provider is None:
                    raise RuntimeError("Configure a provider before issuing tickets")
                response = self.server.shop.new(data["theme"], data.get("game"))
            elif self.path == "/check" and set(data) == {"id"} and re.fullmatch("[0-9a-f]{48}",data["id"]):
                response = self.server.shop.check(data["id"])
            else:
                raise ValueError()
            status = 200
        except (ValueError, TypeError):
            status, response = 400, {"error": "Check your order"}
        except Exception:
            status, response = 503, {"error": "Service unavailable"}
        body = json.dumps(response).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def run():
    os.umask(0o077)
    mode = os.environ.get("PIP_MODE")
    if mode == "local":
        from bonus import LocalBook
        provider = LocalBook()
    elif mode == "overpay":
        key = Path(os.environ["OVERPAY_KEY_FILE"]).read_text().strip()
        if not key:
            raise SystemExit("Set a developer key in OVERPAY_KEY_FILE.")
        provider = Overpay(key)
    else:
        raise SystemExit("Set PIP_MODE to local or overpay.")
    shop = Shop(os.environ["PIP_DB"], zecd, provider)
    shop.check_chain()
    server = HTTPServer(("127.0.0.1", int(os.environ.get("PIP_PORT","8787"))), Handler)
    server.shop = shop
    server.serve_forever()


if __name__ == "__main__":
    run()
