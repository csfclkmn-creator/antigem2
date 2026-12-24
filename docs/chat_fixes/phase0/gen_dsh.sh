#!/bin/bash
# Builds the DeepSeek Harness test chat through the dev app's bridge (adb forward tcp:18238 → 1238), like the app does.
H="x-ag$(cat /tmp/.antidev_tok)_9qx: 1"; B=http://127.0.0.1:18238/api/dsh
LOG=/tmp/phonescripts/gen_dsh.log
ID=$(cat /tmp/phonescripts/gen_dsh.id 2>/dev/null)
post() { curl -s -m ${3:-120} -H "$H" -H 'Content-Type: application/json' --data "$2" "$B$1"; }
if [ -z "$ID" ]; then
  ID="session-$(uuidgen | tr A-Z a-z)"; echo $ID > /tmp/phonescripts/gen_dsh.id
  post /start '{}' 300 >> $LOG; echo >> $LOG
  post /rpc "{\"method\":\"session/working-directory/set\",\"params\":{\"sessionId\":\"$ID\",\"path\":\"/data/user/0/ai.antidev/files/home/projects/perftest\"}}" >> $LOG; echo >> $LOG
  post /approvals "{\"session_id\":\"$ID\",\"mode\":\"full\"}" >> $LOG; echo >> $LOG
fi
n=0
while IFS= read -r P; do
  n=$((n+1))
  [ -f /tmp/phonescripts/gen_stop ] && { echo stopped >> $LOG; exit 0; }
  [ $n -le $(cat /tmp/phonescripts/gen_dsh.done 2>/dev/null || echo 0) ] && continue
  echo "=== turn $n $(date +%H:%M:%S) $ID" >> $LOG
  body=$(python3 -c 'import json,sys; print(json.dumps({"method":"session/query","params":{"sessionId":sys.argv[1],"contentBlocks":[{"type":"text","text":sys.argv[2]}]},"timeout_ms":600000}))' "$ID" "$P")
  post /rpc "$body" 620 | head -c 400 >> $LOG; echo >> $LOG
  # wait until the chat has this turn and is not running
  for i in $(seq 1 720); do
    sleep 5
    info=$(curl -s -m 20 -H "$H" $B/sessions | python3 -c 'import json,sys; s=[x for x in json.load(sys.stdin)["sessions"] if x["id"]==sys.argv[1]]; print(("%d %s" % (s[0]["turns"], s[0]["running"])) if s else "0 True")' "$ID" 2>/dev/null)
    t=${info% *}; r=${info#* }
    [ "${t:-0}" -ge $n ] && [ "$r" = "False" ] && break
  done
  last=$(curl -s -m 60 -H "$H" "$B/transcript?session=$ID&tail=1" | python3 -c 'import json,sys; ev=json.load(sys.stdin)["transcript"]["events"]; e=[x for x in ev if x.get("type")=="turn/end"]; print(json.dumps(e[-1]["data"]["reason"])[:300] if e else "none")')
  echo "turn end: $last" >> $LOG
  case "$last" in *'"error"'*) echo "STOP on error" >> $LOG; exit 1;; esac
  echo "=== turn $n done $(date +%H:%M:%S) status=$st" >> $LOG
  echo $n > /tmp/phonescripts/gen_dsh.done
done < /tmp/phonescripts/prompts.txt
echo "ALL DONE" >> $LOG
