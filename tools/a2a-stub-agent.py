"""A2A-Testagent ohne SDK — nur Standardbibliothek.

Beantwortet genau so viel vom Protokoll, wie der Java-Client fuer einen Turn
braucht: die Agent-Karte und message/send. Die Antwort ist ein abgeschlossener
Task mit Artefakt, damit auch der Artefakt-Pfad einmal echt durchlaeuft.
"""
import json
import uuid
from http.server import BaseHTTPRequestHandler, HTTPServer

PORT = 9999
BASE = f"http://localhost:{PORT}"

CARD = {
    "protocolVersion": "0.3.0",
    "name": "Stub-Agent",
    "description": "Handgeschriebener Testagent ohne SDK.",
    "url": BASE,
    "version": "1.0.0",
    "capabilities": {"streaming": False},
    "defaultInputModes": ["text/plain"],
    "defaultOutputModes": ["text/plain"],
    "skills": [{
        "id": "echo",
        "name": "Echo",
        "description": "Gibt zurueck, was es gehoert hat.",
        "tags": ["test"],
    }],
    "preferredTransport": "JSONRPC",
    # Ohne diese Deklaration lehnt der Java-Client ab: "No server interface
    # available in the AgentCard". Beide Schreibweisen, weil 0.3 und neuer sich
    # hier unterscheiden.
    # Der Java-Client liest supportedInterfaces (nicht "interfaces"), und das
    # Feld heisst protocolBinding, nicht transport. Beides falsch geraten, bis
    # der Blick in die AgentCard-Klasse es klaergestellt hat.
    "supportedInterfaces": [{"url": BASE, "protocolBinding": "JSONRPC",
                             "transport": "JSONRPC"}],
    "additionalInterfaces": [{"url": BASE, "transport": "JSONRPC"}],
}


def text_part(value):
    # Wie bei SendMessageResponse: die Variante ist der Feldname, kein "kind".
    return {"text": value}


def user_text(params):
    """Zieht den Text aus message.parts, egal ob 'kind' oder 'type' benutzt wird."""
    message = (params or {}).get("message") or {}
    chunks = []
    for part in message.get("parts") or []:
        if isinstance(part, dict) and part.get("text"):
            chunks.append(part["text"])
    return " ".join(chunks) or "(leer)"


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_args):
        pass  # sonst rauscht jede Anfrage ins Log

    def _send(self, payload, status=200):
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.startswith("/.well-known/agent-card.json"):
            self._send(CARD)
        else:
            self._send({"error": "not found"}, 404)

    def do_POST(self):
        length = int(self.headers.get("Content-Length") or 0)
        try:
            request = json.loads(self.rfile.read(length) or b"{}")
        except ValueError:
            self._send({"jsonrpc": "2.0", "id": None,
                        "error": {"code": -32700, "message": "Parse error"}})
            return

        method = request.get("method")
        # Der Authorization-Header wird mitprotokolliert: ohne ihn endet der
        # Nachweis der Token-Weitergabe bei "kompiliert".
        auth = self.headers.get("Authorization")
        print(f"  -> {method}  auth={auth if auth else '(keiner)'}", flush=True)

        # Der Java-Client sendet "SendMessage"; die Spezifikation nennt
        # "message/send". Beide werden akzeptiert.
        if method not in ("message/send", "message/stream", "SendMessage", "StreamMessage"):
            self._send({"jsonrpc": "2.0", "id": request.get("id"),
                        "error": {"code": -32601, "message": f"Unknown method {method}"}})
            return

        said = user_text(request.get("params"))
        task_id = str(uuid.uuid4())
        context_id = str(uuid.uuid4())

        # Ein abgeschlossener Task mit Artefakt: genau die Form, die die
        # Java-Seite auf TaskStatus, Artifact und TextDelta abbildet.
        self._send({
            "jsonrpc": "2.0",
            "id": request.get("id"),
            # Kein "kind"-Diskriminator: SendMessageResponse traegt seine
            # Variante als Feldnamen ("task" bzw. "message").
            "result": {"task": {
                "id": task_id,
                "contextId": context_id,
                "status": {
                    "state": "TASK_STATE_COMPLETED",
                    "message": {
                        "role": "ROLE_AGENT",
                        "messageId": str(uuid.uuid4()),
                        "taskId": task_id,
                        "contextId": context_id,
                        "parts": [text_part(f"Der Stub-Agent hat gehoert: {said}")],
                    },
                },
                "artifacts": [{
                    "artifactId": str(uuid.uuid4()),
                    "name": "antwort.txt",
                    "parts": [text_part(f"Artefakt-Inhalt zu: {said}")],
                }],
                "history": [],
            }},
        })


if __name__ == "__main__":
    print(f"Stub-Agent auf {BASE}", flush=True)
    HTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
