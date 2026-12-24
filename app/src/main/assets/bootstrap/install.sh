# Sourced by the installer's private Bash PTY. The arguments come from TermuxTool only.
# Keep results off the scrollback so wrapping, clearing the screen and user input have no effect.
report() {
    printf '%s\n' "$1" >> "$setup/status" || exit 1
}

finish() {
    trap - INT
    report "exit $1"
    if [ "$1" = 0 ]; then
        exit 0
    fi
    printf '\n[exit %s]\n' "$1"
    unset DEBIAN_FRONTEND
    exec "$PREFIX/bin/bash" -i
}

trap 'finish 130' INT
run() {
    printf '\033[1;36m$'
    printf ' %q' "$@"
    printf '\033[0m\n'
    "$@" || finish "$?"
}

plugin() {
    local name="$1" revision="$2" dir
    if [ -e "$HOME/.zsh/$name" ] || [ -L "$HOME/.zsh/$name" ]; then return; fi
    run mkdir -p "$HOME/.zsh"
    dir="$setup/$name"
    run git init -q "$dir"
    run git -C "$dir" fetch --depth=1 "https://github.com/zsh-users/$name.git" "$revision"
    run git -C "$dir" checkout -q --detach "$revision"
    run mv -Tn "$dir" "$HOME/.zsh/$name"
}

export DEBIAN_FRONTEND=noninteractive
options=(-y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold)
report UPGRADE
if [ "$repair" = yes ]; then
    run dpkg --force-confdef --force-confold --configure -a
fi
# pkg upgrade refreshes the mirror's package lists before apt full-upgrade.
run pkg upgrade "${options[@]}"
report INSTALL
run pkg install "${options[@]}" "$@"

report VERIFY
for package in "$@"; do
    printf '$ dpkg-query -W -f=%q %q\n' '${db:Status-Status}' "$package"
    state=$(dpkg-query -W -f='${db:Status-Status}' "$package") || finish 1
    printf '%s %s\n' "$package" "$state"
    [ "$state" = installed ] || finish 1
    case "$package" in
        git|python|npm|zsh|clang|zip|unzip) run command -v "$package" ;;
        ripgrep) run command -v rg ;;
        openssh) run command -v ssh ;;
        nodejs-lts) run command -v node ;;
    esac
done

report ZSH
plugin zsh-autosuggestions 85919cd1ffa7d2d5412f6d3fe437ebdbeeec4fc5
plugin zsh-syntax-highlighting 0bfcb582e71d3abe604ce67bc0fe5a21f377507e
if [ ! -e "$HOME/.zshrc" ] && [ ! -L "$HOME/.zshrc" ]; then
    run cp -n "$setup/zshrc" "$HOME/.zshrc"
fi
run mkdir -p "$HOME/.termux"
if [ ! -e "$HOME/.termux/shell" ] && [ ! -L "$HOME/.termux/shell" ]; then
    run ln -s "$PREFIX/bin/zsh" "$HOME/.termux/shell"
fi
finish 0
