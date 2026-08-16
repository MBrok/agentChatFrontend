#!/bin/zsh
# Legt Beispieldaten an: MCP-Server, drei lokale Agenten, den Stub-Agenten.
#
# Gedacht fuer das memory-Profil, wo jeder Neustart die Datenbank leert. Gegen
# Postgres laeuft es genauso, legt dort aber dauerhaft an.
#
#   tools/seed-examples.sh [http://localhost:8080]
#
# Wiederholtes Ausfuehren meldet 409 fuer alles, was es schon gibt — das ist in
# Ordnung und kein Fehler.
set -u
API="${1:-http://localhost:8080}/api"

post() { curl -s -X POST "$API/$1" -H 'Content-Type: application/json' -d "$2"; }

echo "MCP-Server…"
SID=$(post settings/mcp-servers '{
  "key":"everything","displayName":"Everything (Testserver)",
  "transport":"STREAMABLE_HTTP","url":"http://localhost:3001/mcp","enabled":true}' \
  | python3 -c 'import sys,json;print(json.load(sys.stdin).get("id",""))' 2>/dev/null)
[ -n "$SID" ] && echo "  angelegt" || echo "  uebersprungen (existiert schon oder Server nicht erreichbar)"

# Kurz warten: die Verbindung kommt im Hintergrund hoch, und ein Agent soll
# seine Werkzeuge gleich zugeordnet bekommen.
sleep 5

echo "Lokale Agenten…"
if [ -n "$SID" ]; then
  post settings/model-profiles "{
    \"name\":\"Mit Werkzeugen\",
    \"systemPrompt\":\"Nutze die verfuegbaren Werkzeuge, wenn sie bei der Frage helfen. Sage dazu, welches du benutzt hast.\",
    \"temperature\":0.2,\"mcpServerIds\":[\"$SID\"]}" > /dev/null
  echo "  Mit Werkzeugen"
fi
post settings/model-profiles '{
  "name":"Knapp & praezise",
  "systemPrompt":"Antworte so kurz wie moeglich. Keine Einleitungen, keine Zusammenfassungen. Wenn eine Zahl reicht, nenne nur die Zahl.",
  "temperature":0.3}' > /dev/null && echo "  Knapp & praezise"
post settings/model-profiles '{
  "name":"Erklaerbaer",
  "systemPrompt":"Erklaere alles ausfuehrlich und mit einem Alltagsbeispiel. Sprich Deutsch.",
  "temperature":0.8,"maxTokens":1200}' > /dev/null && echo "  Erklaerbaer"

echo "Remote-Agent…"
post settings/a2a-agents '{
  "name":"Stub-Agent","baseUrl":"http://localhost:9999","authType":"NONE"}' > /dev/null \
  && echo "  Stub-Agent (braucht tools/a2a-stub-agent.py auf Port 9999)"

echo
echo "Stand:"
curl -s "$API/settings/mcp-servers" | python3 -c 'import sys,json;[print("  MCP  ",s["displayName"],"|",s["status"],"|",len(s["tools"]),"Tools") for s in json.load(sys.stdin)]'
curl -s "$API/settings/model-profiles" | python3 -c 'import sys,json;[print("  Lokal",p["name"],"|",len(p["mcpServerIds"]),"Werkzeug-Server") for p in json.load(sys.stdin)]'
curl -s "$API/settings/a2a-agents" | python3 -c 'import sys,json;[print("  Remote",a["name"],"| Karte:",bool(a["card"])) for a in json.load(sys.stdin)]'
