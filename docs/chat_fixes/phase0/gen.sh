#!/system/bin/sh
# gen.sh <claude|codex|opencode|agy> : builds a long test chat for docs/chat_fixes Phase 0.3 (one prompt per line of prompts.txt)
A=$1
T=/data/user/0/ai.antidev/files/usr/tmp
LOG=$T/gen_$A.log
ID_FILE=$T/gen_$A.id
export RUN_DIR=/data/user/0/ai.antidev/files/home/projects/perftest
n=0
while IFS= read -r P; do
  n=$((n+1))
  if [ -f $T/gen_stop ]; then echo "stopped" >> $LOG; exit 0; fi
  ID=$(cat $ID_FILE 2>/dev/null)
  echo "=== turn $n $(date +%H:%M:%S) id=$ID" >> $LOG
  case $A in
    claude)
      if [ -z "$ID" ]; then ID=$(cat /proc/sys/kernel/random/uuid); echo $ID > $ID_FILE
        sh $T/agent_run.sh claude -p --model sonnet --permission-mode bypassPermissions --session-id $ID "$P" < /dev/null >> $LOG 2>&1
      else
        sh $T/agent_run.sh claude -p --model sonnet --permission-mode bypassPermissions --resume $ID "$P" < /dev/null >> $LOG 2>&1
      fi ;;
    codex)
      if [ -z "$ID" ]; then
        sh $T/agent_run.sh codex exec --skip-git-repo-check --dangerously-bypass-approvals-and-sandbox --json "$P" < /dev/null > $T/gen_codex_first.jsonl 2>> $LOG
        grep -o '"thread_id":"[^"]*"' $T/gen_codex_first.jsonl | head -1 | cut -d'"' -f4 > $ID_FILE
        tail -c 1500 $T/gen_codex_first.jsonl >> $LOG
      else
        sh $T/agent_run.sh codex exec resume --skip-git-repo-check --dangerously-bypass-approvals-and-sandbox $ID "$P" < /dev/null >> $LOG 2>&1
      fi ;;
    opencode)
      if [ -z "$ID" ]; then
        sh $T/agent_run.sh opencode run --format json "$P" < /dev/null > $T/gen_opencode_first.jsonl 2>> $LOG
        grep -o '"sessionID":"[^"]*"' $T/gen_opencode_first.jsonl | head -1 | cut -d'"' -f4 > $ID_FILE
        tail -c 1500 $T/gen_opencode_first.jsonl >> $LOG
      else
        sh $T/agent_run.sh opencode run -s $ID "$P" < /dev/null >> $LOG 2>&1
      fi ;;
    agy)
      if [ -z "$ID" ]; then
        sh $T/agent_run.sh agy --output-format json --dangerously-skip-permissions -p "$P" < /dev/null > $T/gen_agy_first.json 2>> $LOG
        grep -oE '"(conversation_id|conversationId|cascade_id|cascadeId)" *: *"[^"]*"' $T/gen_agy_first.json | head -1 | sed -E 's/.*"([^"]*)"$/\1/' > $ID_FILE
        tail -c 1500 $T/gen_agy_first.json >> $LOG
      else
        sh $T/agent_run.sh agy --dangerously-skip-permissions --conversation $ID -p "$P" < /dev/null >> $LOG 2>&1
      fi ;;
  esac
  echo "=== turn $n done $(date +%H:%M:%S) exit=$?" >> $LOG
done < $T/prompts.txt
echo "ALL DONE" >> $LOG
