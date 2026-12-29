# Lockdown

Concentration software for [Omarchy](https://omarchy.org) laptops and Android phones. Start a lockdown on either device and the other one locks too. There's no early exit: once it's running, you wait it out.

## What it does

**On the laptop** (pick from the launcher, the bar icon or `lockdown`):

- **Focus session**: choose one or more workspaces and a time. Only the programs on those workspaces and the browser tabs you have open stay usable. New windows of anything else are moved out of sight until the session ends (not closed, so nothing is lost). Workspace switching is turned off, and the browser can only open the sites you had open (plus `focus-allow.txt`).
- **Focus**: the current window goes fullscreen and every keybinding is off until the time is up.
- **Internet block**: all outgoing traffic is dropped except your LAN, Tailscale, DNS and the hosts in `allow.txt`. The keyboard stays usable.
- **Focus + internet block**: both.
- **Lockout**: the opposite of a focus session. Instead of choosing what you *can* use, block your time sinks (X, YouTube, Instagram, Minecraft…) on the laptop and phone and leave everything else working. Pick them from a list ranked by how much time you actually spend on each (from Track Everything, see [Lockout list](#lockout-list), if you use it). Lockouts run alongside the other modes, so you can be locked out of X all day and still start focus sessions. During a lockout the list can only grow.
- **Bedtime** (optional): the laptop locks every night inside a window you choose, with warnings 15, 5 and 1 minute before. There is no password and no early unlock, rebooting comes back to the lock, and your programs keep running behind it. `sudo` is off until morning too.

Links other apps try to open during a lockdown are held and opened when it ends, so nothing can pull you out of the locked window.

**On the phone**: a black lock screen with a countdown. Only your Phone, Messages, Clock, Google Keep, Recorder, Waking Up, Claude, Gemini (with the Google app it runs in) and pm apps and your keyboards work (each has a button on the lock screen); anything else bounces back to the lock screen and the notification shade is closed (so Settings is out of reach). Bedtime applies to the phone too. Starting a lockdown on the phone puts a full-screen lock screen with a countdown over the laptop (above every window and the bar, holding the keyboard and mouse) until the phone unlocks; starting one on the laptop locks the phone. If the laptop was off or asleep, it catches up when the lockdown service starts. A lockout started on either one applies to both straight away.

## Requirements

- Laptop: Omarchy (Hyprland 0.57 or later, with its Lua `hyprctl eval`), `python3`, `jq`, `nftables`. Optional: `qrencode` (pairing QR code), `bubblewrap` (the Downloads-only file manager in focus sessions).
- Browser site limits work with **Chromium** (Omarchy's default) and **Helium**.
- Phone: Android 13 or later.

## Install

### Laptop

```bash
git clone https://github.com/georgeamccarthy/lockdown ~/.local/share/lockdown-src
cd ~/.local/share/lockdown-src
./install.sh
```

The installer links the `lockdown` command to the checkout, installs a small root helper (with a sudoers rule so lockdowns can start without a password), a systemd user service, launcher entries (Lockdown, and Lockout which opens straight to the lockout picker) and the bar icon, and offers to set up bedtime. Re-run it after a `git pull` to update. `./uninstall.sh` removes everything.

To add Lockdown and Lockout to the Omarchy menu, add these lines to `~/.config/omarchy/extensions/omarchy-menu.jsonc`:

```jsonc
"lockdown": {"icon":"󰌾","label":"Lockdown","action":"$HOME/.local/bin/lockdown","aliases":["lockdown","focus"],"description":"Focus session, lock a window, or block the internet"},
"lockout": {"icon":"󰂭","label":"Lockout","action":"$HOME/.local/bin/lockdown lockout","aliases":["lockout","block"],"description":"Block your time sinks (X, YouTube, Instagram…) on laptop + phone"},
```

### Phone

1. Download `lockdown.apk` from the [latest release](https://github.com/georgeamccarthy/lockdown/releases/latest) and install it.
2. Open it and turn the blocker on under Accessibility. Android hides that switch for sideloaded apps at first: if it's greyed out, go to **App info → ⋮ → Allow restricted settings**, then try again.
3. Allow notifications and let it ignore battery optimisation (so the sync connection survives doze).
4. Tap **Allow updates** on its start screen (lets it install apps) so it can update itself from new releases. The first update may ask for one tap; after that they install silently. Updates never install during a lockdown or lockout.
5. On the laptop run `lockdown pair` and scan the QR code with the phone's camera (or paste the link into the app).

The phone works on its own too: skip pairing and set a bedtime in the app.

## Use

```
lockdown                 open the picker
lockdown session <min>   focus session on the current workspace
lockdown focus <min>     lock the current window
lockdown net <min>       block the internet
lockdown both <min>      focus + internet block
lockdown lockout [min]   block your lockout list on laptop + phone (no minutes: pick, then start)
lockdown lockout edit    choose what's on it, from your most-used sites and apps
lockdown lockout top     your most-used sites and apps (Track Everything), ● = on the list
lockdown lockout add|remove|list ...
lockdown status          what's locked and for how long
lockdown pair            QR code for the phone app
lockdown bedtime HH:MM-HH:MM            change bedtime on the laptop and phone
lockdown bedtime off                    no bedtime, on both
lockdown bedtime tonight HH:MM[-HH:MM]  just for tonight (reverts itself next morning)
```

## Configuration

Everything lives in `~/.config/lockdown/`:

| File | What it's for |
| --- | --- |
| `config.json` | `topic` (the private sync channel, generated at install), `server` (ntfy server), `browser` (`chromium` or `helium`), `file_manager` (`nautilus` or `strata`) |
| `allow.txt` | Hosts, IPs or CIDR ranges reachable during an internet block |
| `focus-allow.txt` | Sites always allowed in a focus session (host for a whole site, host/path for one page) |
| `lockout.txt` | Blocked during a lockout: sites (`x.com`, subdomains included) and apps (a laptop window class like `com.mojang.minecraft`, or an Android package like `com.instagram.android`). A site and its app count as one (`x.com` also blocks `twitter.com` and the X app). |

### Lockout list

`lockdown lockout edit` toggles entries in a menu. With a Track Everything server (my self-hosted screen-time tracker; anything that answers its `GET /api/rollup?from=&to=` with `{devices, rows: [[device_id, "web"|"app", host-or-app, hour, ms]]}` works) it starts from your most-used sites and apps over the last 30 days across both devices: set `track_server` and `track_token` (a read-only `viewer` device token) in `config.json`. Without it the menu shows your list and an Add… entry. Browsers, terminals, launchers and system UI are never suggested.

Bedtime: `lockdown bedtime 23:30-06:30` sets it on the laptop and the phone; changing it in the phone app does the same. It's one setting: the newest change wins, and a device that was off catches up when it's back. `lockdown bedtime tonight 00:00` moves it for one night only. A change that arrives during a lockdown applies when it ends. Restart the service after editing `config.json`: `systemctl --user restart lockdown`.

### Releasing the phone app

`android/release.sh "what changed"` builds the signed APK, publishes it as a GitHub release (`lockdown.apk` and `version.txt`, the version code), and sends `UPDATE <version-code>` on the sync topic so the phone installs it within seconds. Phones also check every 6 hours. It bumps the version if the current one is already released. You'll need `gh` and `android/keystore.properties` pointing at the release key.

## How it works

- **Keybindings off**: an empty Hyprland submap swallows every binding. The `lockdown daemon` user service re-enters it if anything drops it, keeps the locked window focused and fullscreen, and lifts everything at the end.
- **Focus sessions**: the allowed sites are read from the browser's session file and written as a Chromium managed policy (`/etc/chromium/policies/managed/lockdown-focus.json`) that blocks everything else, plus `chrome://` pages, devtools and incognito. Workspace keys are unbound for the session and restored with `hyprctl reload`. Other programs' windows go to a hidden special workspace.
- **Lockout**: blocked sites go into the same managed policy as `URLBlocklist` entries (Chrome's policy directory too, if it's installed). Windows of blocked apps go to a hidden special workspace (`special:lockout`) and come back when it ends. The phone sends blocked apps to the home screen and, in a browser, reads the address bar through the accessibility service and goes back off blocked sites. Sync message: `OUT <end-time> <device> <a,b,...>` (end time 0 just updates the phone's copy of the list). Anything that can post to the topic can start one: `OUT <end-time> <name> -` locks both devices out of their own lists, e.g. from a scheduler on a server when a calendar block starts.
- **Internet block**: an `nftables` table (`inet lockdown`) that rejects outgoing traffic except the allowlist, re-resolved every 2 minutes.
- **Bedtime**: `lockdown-bedtime` (root, checked every minute) switches to a text console of its own and tells the kernel to refuse console switches (`VT_LOCKSWITCH`), so the desktop gets no screen, keyboard or mouse. Meanwhile `sudo`, `su` and `pkexec` are bind-mounted `nosuid`, a polkit rule refuses admin actions, new logins are refused (`/run/nologin`) and remote sessions are closed. At boot the same service runs before the login screen. If it's killed it restarts with the console still locked; if the lock can't be held, the laptop powers off. To try it: `sudo systemd-run /usr/local/bin/lockdown-bedtime screen --until $(date -d '+1 min' +%s)`.
- **Root helper**: `/usr/local/bin/lockdown-net` is the only thing that runs as root. It takes its lists on stdin, accepts only hostname/IP/URL-shaped lines, and never reads a file it's given.
- **Sync**: plain-text messages (`LOCK <end-time> <device>`, which the phone answers with `ACK <end-time> <device>`) on a [ntfy](https://ntfy.sh) topic. Both sides reconnect with the last message they saw, so a lockdown sent while one was offline still arrives. The topic name is the only secret: keep the `lockdown pair` link private, since anyone who has it can lock your devices and change your bedtime (they can't unlock them or read anything). If a paired phone doesn't confirm a lockdown within two minutes, the laptop shows a warning. To use your own ntfy server, set `server` in `config.json` and pair again.
- **Phone**: an Accessibility Service watches which app is in front and returns to the lock screen when it isn't allowed. A foreground service holds the sync connection, and the lock survives reboots.
- State and a debug log are in `~/.local/state/lockdown/` (`log.jsonl` records every window allowed or moved away and why).

## Limits

This is a commitment device, not security against a determined user. On the laptop: root (or a text console via Ctrl+Alt+F-keys) gets out, and in plain Focus mode browser tabs are still clickable (use a focus session to limit sites). Bedtime on the laptop can be got round by starting another system (macOS, a USB stick), editing the boot options, or a root process left running from before bedtime. On the phone: safe mode, adb, or turning the blocker off before a lockdown starts gets round it.

## Licence

MIT
