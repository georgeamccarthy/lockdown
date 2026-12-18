#!/bin/bash
# Install Lockdown for the current user on Omarchy (Hyprland). Re-run any time to update; your settings are kept.
#   ./install.sh                         install, asking whether to set up bedtime
#   ./install.sh --bedtime 00:00-06:00   also lock the laptop every night in that window
#   ./install.sh --no-bedtime            skip the bedtime question
# The command is linked to this checkout, so keep the folder where it is (git pull + re-run to update).
set -euo pipefail
REPO=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
CONF=~/.config/lockdown
BIN=~/.local/bin/lockdown
PLUGIN_ID=georgeamccarthy.lockdown

bed=ask
case "${1-}" in
  --bedtime) bed="${2:?--bedtime HH:MM-HH:MM}" ;;
  --no-bedtime) bed=no ;;  # (an existing bedtime is kept)
  "") ;;
  *) sed -n '2,6p' "$0"; exit 2 ;;
esac

say() { printf '\033[1m==> %s\033[0m\n' "$*"; }
warn() { printf '\033[33m!!  %s\033[0m\n' "$*"; }

[[ $EUID -ne 0 ]] || { echo "Run as your normal user (it uses sudo where needed)."; exit 1; }
missing=()
for c in hyprctl python3 jq nft notify-send sudo omarchy-menu-select omarchy-menu-input; do
  command -v "$c" >/dev/null || missing+=("$c")
done
(( ${#missing[@]} == 0 )) || { echo "Missing: ${missing[*]} (Lockdown needs Omarchy with Hyprland, plus jq and nftables)"; exit 1; }
command -v qrencode >/dev/null || warn "qrencode not found: \`lockdown pair\` will print a link instead of a QR code (sudo pacman -S qrencode)"
command -v bwrap >/dev/null || warn "bubblewrap not found: the Downloads-only file manager in focus sessions won't open (sudo pacman -S bubblewrap)"

say "Linking $BIN -> $REPO/laptop/lockdown"
mkdir -p ~/.local/bin
ln -sfn "$REPO/laptop/lockdown" "$BIN"

say "Settings in $CONF"
mkdir -p "$CONF"
if [[ ! -e $CONF/config.json ]]; then
  browser=chromium; [[ -x /usr/bin/helium-browser ]] && browser=helium
  files=nautilus; [[ -x /usr/bin/strata ]] && files=strata
  jq -n --arg topic "lockdown-$(head -c 16 /dev/urandom | od -An -tx1 | tr -d ' \n')" --arg b "$browser" --arg f "$files" \
    '{server: "https://ntfy.sh", topic: $topic, device: "laptop", browser: $b, file_manager: $f}' > "$CONF/config.json"
  chmod 600 "$CONF/config.json"
  echo "   created config.json (browser: $browser, file manager: $files, new private sync topic: pair the phone again with `lockdown pair`)"
fi
for f in allow.txt focus-allow.txt lockout.txt; do [[ -e $CONF/$f ]] || cp "$REPO/config/$f" "$CONF/$f"; done

say "Installing the root helper (internet block, browser site policy) + sudoers rule"
sudo install -o root -g root -m755 "$REPO/laptop/lockdown-net" /usr/local/bin/lockdown-net
rule=$(mktemp); echo "$USER ALL=(root) NOPASSWD: /usr/local/bin/lockdown-net" > "$rule"
sudo visudo -cqf "$rule" && sudo install -o root -g root -m440 "$rule" /etc/sudoers.d/lockdown
rm -f "$rule"

browser=$(jq -r '.browser // "chromium"' "$CONF/config.json")
real=/usr/bin/helium-browser; [[ $browser == chromium ]] && real=/usr/bin/chromium
shim=/usr/local/bin/$(basename "$real")
if [[ -x $real ]]; then
  if [[ ! -e $shim ]] || grep -qE 'lockdown"? hold' "$shim"; then
    say "Installing $shim (holds links other apps open during a lockdown)"
    sed "s|^REAL=.*|REAL=$real|" "$REPO/laptop/lockdown-browser-shim" | sudo install -o root -g root -m755 /dev/stdin "$shim"
  else
    warn "$shim already exists (not ours), so links opened during a lockdown won't be held. The locked window still keeps focus."
  fi
fi

say "Starting the lockdown user service"
mkdir -p ~/.config/systemd/user ~/.local/share/applications
install -m644 "$REPO/laptop/lockdown.service" ~/.config/systemd/user/lockdown.service
for app in lockdown lockout; do  # launcher entries
  rm -f ~/.local/share/applications/$app.desktop  # never write through an old symlink
  sed "s|@BIN@|$BIN|" "$REPO/laptop/$app.desktop" > ~/.local/share/applications/$app.desktop
done
systemctl --user daemon-reload
systemctl --user enable lockdown.service >/dev/null 2>&1
systemctl --user restart lockdown.service

if [[ -d ~/.config/omarchy ]] && command -v omarchy >/dev/null; then
  say "Adding the bar icon"
  mkdir -p ~/.config/omarchy/plugins
  ln -sfn "$REPO/omarchy-plugin" ~/.config/omarchy/plugins/$PLUGIN_ID
  omarchy plugin list 2>/dev/null | grep -q "^$PLUGIN_ID .*enabled" || omarchy plugin enable $PLUGIN_ID >/dev/null 2>&1 \
    || warn "Couldn't enable the bar icon: run \`omarchy plugin enable $PLUGIN_ID\`"
fi

[[ $bed == no && -e /etc/lockdown/bedtime.conf ]] && bed=keep
if [[ $bed == ask ]]; then
  if [[ -e /etc/lockdown/bedtime.conf ]]; then bed=keep
  elif [[ -t 0 ]]; then
    echo; echo "Bedtime locks this laptop every night in a window you choose, with no way to unlock it early (and locks the phone)."
    read -rp "Bedtime window, e.g. 00:00-06:00 (blank for none): " bed; bed=${bed:-no}
  else bed=no; fi
fi
if [[ $bed =~ ^([01][0-9]|2[0-3]):[0-5][0-9]-([01][0-9]|2[0-3]):[0-5][0-9]$ ]]; then
  say "Bedtime ${bed%-*}–${bed#*-}: the laptop locks inside it (warnings 15, 5 and 1 min before)"
  sudo install -d -m755 /etc/lockdown
  printf '# Bedtime window (24h HH:MM). Change with: ./install.sh --bedtime HH:MM-HH:MM\nSTART=%s\nEND=%s\nAT=%s\n' "${bed%-*}" "${bed#*-}" "$(date +%s)" \
    | sudo install -o root -g root -m644 /dev/stdin /etc/lockdown/bedtime.conf
  bed=keep
elif [[ $bed != no && $bed != keep ]]; then
  echo "Bedtime must look like 00:00-06:00"; exit 1
fi
if [[ $bed == keep ]]; then
  sudo install -o root -g root -m755 "$REPO/laptop/lockdown-bedtime" /usr/local/bin/lockdown-bedtime
  sudo install -o root -g root -m644 "$REPO/laptop/lockdown-bedtime.service" "$REPO/laptop/lockdown-bedtime.timer" \
    "$REPO/laptop/lockdown-bedtime-screen.service" /etc/systemd/system/
  sudo systemctl daemon-reload
  sudo systemctl enable lockdown-bedtime-screen.service >/dev/null 2>&1
  sudo systemctl enable --now lockdown-bedtime.timer >/dev/null 2>&1
fi

echo
say "Done. Open Lockdown from the app launcher or the bar icon, or run \`lockdown\`."
echo "    Phone: install the Android app (see README), then run \`lockdown pair\` and scan the code."
grep -q '"lockdown"' ~/.config/omarchy/extensions/omarchy-menu.jsonc 2>/dev/null \
  || echo "    Optional: add Lockdown to the Omarchy menu, see README."
