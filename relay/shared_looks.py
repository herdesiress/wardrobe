"""Ephemeral room relay. Bind locally and serve through an HTTPS reverse proxy."""
import hmac
import json
import os
import re
import time
import uuid
from http.server import BaseHTTPRequestHandler, HTTPServer

MAX_REQUEST = 4096
MAX_RESPONSE = 65536
MAX_PLAYERS = 64
MAX_SCOPES = 32
TTL = 8
SLOT = re.compile(r"[a-z_]{1,32}")
MODEL = re.compile(r"mcc:island_cosmetics/[a-z0-9_./-]+(?:\|[-0-9.,Ee]+(?:\|[0-9A-Fa-f]{6}(?:,[0-9A-Fa-f]{6}){3})?)?")
COUNTRY = re.compile(r"[a-z]{2}")
SCOPE = re.compile(r"[a-z0-9.\[\]:_-]{1,260}")


class Relay:
    def __init__(self):
        self.scopes = {}

    def exchange(self, request, now):
        scope = request["scope"]
        player = request["player"]
        looks = request["looks"]
        country = request.get("country", "")
        if not isinstance(country, str) or (country and not COUNTRY.fullmatch(country)):
            raise ValueError("Invalid country")
        if not isinstance(scope, str) or not SCOPE.fullmatch(scope):
            raise ValueError("Invalid scope")
        if not isinstance(player, str) or str(uuid.UUID(player)) != player:
            raise ValueError("Invalid player")
        if not isinstance(looks, dict) or len(looks) > 16:
            raise ValueError("Invalid looks")
        for slot, model in looks.items():
            if not SLOT.fullmatch(slot) or not isinstance(model, str) or len(model) > 240 or not MODEL.fullmatch(model):
                raise ValueError("Invalid model")
        for key, room in list(self.scopes.items()):
            for peer, (expires, _, _) in list(room.items()):
                if expires <= now:
                    del room[peer]
            if not room:
                del self.scopes[key]
        if scope not in self.scopes and len(self.scopes) >= MAX_SCOPES:
            raise OverflowError
        room = self.scopes.setdefault(scope, {})
        if looks or country:
            if player not in room and len(room) >= MAX_PLAYERS:
                raise OverflowError
            room[player] = (now + TTL, looks, country)
        else:
            room.pop(player, None)
        response = {}
        countries = {}
        size = len(b'{"peers":{},"countries":{}}')
        for peer, (_, model, flag) in sorted(room.items(), key=lambda entry: -entry[1][0]):
            if peer == player:
                continue
            addition = len(json.dumps({peer: model}, separators=(",", ":"))) + 1
            if flag:
                addition += len(json.dumps({peer: flag}, separators=(",", ":"))) + 1
            if size + addition > MAX_RESPONSE:
                break
            size += addition
            response[peer] = model
            if flag:
                countries[peer] = flag
        return {"peers": response, "countries": countries}


def serve():
    token = os.environ.get("ISLAND_LOOKS_KEY", "")
    if not re.fullmatch(r"[A-Za-z0-9._~-]{16,128}", token):
        raise SystemExit("Set ISLAND_LOOKS_KEY to a private key of 16–128 URL-safe characters.")
    secret = f"Bearer {token}".encode()
    relay = Relay()

    class Handler(BaseHTTPRequestHandler):
        def setup(self):
            self.request.settimeout(5)
            super().setup()

        def do_POST(self):
            if self.path != "/v1/looks":
                return self.respond(404, {})
            given = self.headers.get("Authorization", "").encode("utf-8")
            if not hmac.compare_digest(given, secret):
                return self.respond(401, {})
            try:
                size = int(self.headers.get("Content-Length", "0"))
                if not 0 < size <= MAX_REQUEST:
                    return self.respond(413, {})
                request = json.loads(self.rfile.read(size))
                return self.respond(200, relay.exchange(request, time.monotonic()))
            except (TypeError, KeyError, ValueError, AttributeError):
                return self.respond(400, {})
            except OverflowError:
                return self.respond(429, {})

        def respond(self, code, data):
            body = json.dumps(data, separators=(",", ":")).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_):
            pass

    host = os.environ.get("ISLAND_LOOKS_BIND", "127.0.0.1")
    port = int(os.environ.get("PORT", os.environ.get("ISLAND_LOOKS_PORT", "8765")))
    HTTPServer((host, port), Handler).serve_forever()


if __name__ == "__main__":
    serve()
