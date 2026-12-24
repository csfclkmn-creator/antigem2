#!/system/bin/sh
# runs a command with the dev app bridge's environment (as the app's own terminal would)
cd /data/user/0/ai.antidev/files/home || exit 1
while IFS= read -r line; do
  case "$line" in
    [A-Za-z_]*=*) export "$line" ;;
  esac
done < /data/user/0/ai.antidev/files/usr/tmp/bridge_env_now.txt
export HOME=/data/user/0/ai.antidev/files/home
cd "${RUN_DIR:-$HOME/projects}" || exit 1
exec "$@"
