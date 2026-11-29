# lockdown

Personal focus lockdowns for my Omarchy laptop (Hyprland, Asahi) and Pixel phone, kept in sync. Not meant for anyone else's machines.

- `laptop/lockdown`: CLI, picker and `lockdown daemon` (systemd user service). Modes: **Focus session** (only the chosen workspaces' programs + open Helium tabs, via a root Chromium URL policy; other new windows jailed), **This video** (follow the browser's MPRIS session, input captured until it ends), **Focus** (timed, current window, no keybindings), **Internet block** (nftables allowlist), **Focus + internet**.
- `laptop/lockdown-net`: root helper for the nftables block (passwordless via `/etc/sudoers.d/lockdown`).
- `laptop/helium-browser-shim`: installed as `/usr/local/bin/helium-browser`; holds browser opens during a lockdown.
- `laptop/lockdown-bedtime` + `.service`/`.timer`: root timer that powers the laptop off in the bedtime window.
- `laptop/lockdown-rtc-save.service`: writes the system clock to the hardware RTC (macsmc-rtc) at shutdown, so the clock is right at boot before NTP syncs.
- `laptop/helium_tabs.py`: reads the open Helium tabs from its SNSS session file (for focus sessions).
- `android/`: the phone app. Accessibility-service blocker (Phone/Messages/Clock/keyboards only), bedtime schedule, ntfy sync.

Configs (allowlist, bedtime times, menu entry, systemd unit) and the full write-up live in `~/my-configs-omarchy` (see its README "Lockdown" section).
