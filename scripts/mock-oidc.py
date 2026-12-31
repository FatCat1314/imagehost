"""Tiny mock OIDC provider used to smoke-test the SSO flow locally."""
import json
import urllib.parse
from http.server import BaseHTTPRequestHandler, HTTPServer

BASE = "http://127.0.0.1:9099"
PROFILE = {
    "sub": "9f1c0f8e-1234-4c56-9abc-naiximock01",
    "email": "FatCat@Gmail.com",          # deliberately NOT qq/163/126
    "email_verified": True,
    "preferred_username": "fatcat",
    "name": "肥猫测试",
    "picture": "https://example.com/a.png",
}


class Handler(BaseHTTPRequestHandler):
    def _json(self, obj, status=200):
        body = json.dumps(obj).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path == "/.well-known/openid-configuration":
            self._json({
                "issuer": BASE,
                "authorization_endpoint": BASE + "/authorize",
                "token_endpoint": BASE + "/token",
                "userinfo_endpoint": BASE + "/userinfo",
            })
        elif parsed.path == "/authorize":
            q = urllib.parse.parse_qs(parsed.query)
            redirect = q["redirect_uri"][0]
            state = q.get("state", [""])[0]
            target = f"{redirect}?code=mock-code-1&state={urllib.parse.quote(state)}"
            self.send_response(302)
            self.send_header("Location", target)
            self.end_headers()
        elif parsed.path == "/userinfo":
            if self.headers.get("Authorization") != "Bearer mock-access-token":
                self._json({"error": "invalid_token"}, 401)
                return
            self._json(PROFILE)
        else:
            self._json({"error": "not_found"}, 404)

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length).decode()
        form = urllib.parse.parse_qs(raw)
        if self.path != "/token":
            self._json({"error": "not_found"}, 404)
            return
        if form.get("code", [""])[0] != "mock-code-1" or form.get("grant_type", [""])[0] != "authorization_code":
            self._json({"error": "invalid_grant"}, 400)
            return
        self._json({
            "access_token": "mock-access-token",
            "token_type": "Bearer",
            "expires_in": 3600,
            "id_token": "header.payload.sig",
        })


if __name__ == "__main__":
    HTTPServer(("127.0.0.1", 9099), Handler).serve_forever()
