#!/bin/bash
# Remove Lockdown. Refuses while a lockdown is running. Settings in ~/.config/lockdown are kept.
set -euo pipefail
if [[ -x ~/.local/bin/lockdown ]] && ~/.local/bin/lockdown status | grep -qv '^Not locked'; then
  echo "A lockdown is running. Uninstall after it ends."; exit 1
fi
systemctl --user disable --now lockdown.service 2>/dev/null || true
rm -f ~/.config/systemd/user/lockdown.service ~/.local/share/applications/lockdown.desktop ~/.local/share/applications/lockout.desktop ~/.local/bin/lockdown
systemctl --user daemon-reload
if [[ -L ~/.config/omarchy/plugins/georgeamccarthy.lockdown ]]; then
  omarchy plugin disable georgeamccarthy.lockdown >/dev/null 2>&1 || true
  rm -f ~/.config/omarchy/plugins/georgeamccarthy.lockdown
fi
sudo systemctl disable --now lockdown-bedtime.timer lockdown-bedtime-screen.service 2>/dev/null || true
sudo /usr/local/bin/lockdown-net off 2>/dev/null || true
sudo /usr/local/bin/lockdown-net policy-off 2>/dev/null || true
for shim in /usr/local/bin/helium-browser /usr/local/bin/chromium; do
  [[ -f $shim ]] && grep -qE 'lockdown"? hold' "$shim" && sudo rm -f "$shim"
done
sudo rm -f /usr/local/bin/lockdown-net /usr/local/bin/lockdown-bedtime /etc/sudoers.d/lockdown \
  /etc/systemd/system/lockdown-bedtime.service /etc/systemd/system/lockdown-bedtime.timer \
  /etc/systemd/system/lockdown-bedtime-screen.service
sudo rm -rf /etc/lockdown
sudo systemctl daemon-reload
echo "Lockdown removed (settings left in ~/.config/lockdown). On the phone, uninstall the app."
