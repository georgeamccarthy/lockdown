"""Read the URLs of the tabs open in a Chromium-based browser (Chromium, Helium) from its SNSS session file."""
import glob, os, struct, sys
SET_TAB_WINDOW, UPDATE_NAV, SET_SELECTED_NAV, TAB_CLOSED, WINDOW_CLOSED = 0, 6, 7, 16, 17


def _string(b, o):
    n = struct.unpack_from("<i", b, o)[0]; o += 4
    s = b[o:o + n].decode("utf-8", "replace"); o += (n + 3) & ~3
    return s, o


def open_tabs(profile):
    """profile: the browser profile directory, e.g. ~/.config/chromium/Default."""
    files = sorted(glob.glob(f"{profile}/Sessions/Session_*"), key=os.path.getmtime)
    if not files: return []
    data = open(files[-1], "rb").read()
    if data[:4] != b"SNSS": return []
    o = 8
    navs, sel, win, closed = {}, {}, {}, set()
    while o + 3 <= len(data):
        size = struct.unpack_from("<H", data, o)[0]; o += 2
        if size == 0 or o + size > len(data): break
        cid, p = data[o], data[o + 1:o + size]; o += size
        try:
            if cid == UPDATE_NAV:
                tab, idx = struct.unpack_from("<ii", p, 4)
                url, _ = _string(p, 12)
                navs.setdefault(tab, {})[idx] = url; closed.discard(tab)
            elif cid == SET_SELECTED_NAV:
                tab, idx = struct.unpack_from("<ii", p, 0); sel[tab] = idx
            elif cid == SET_TAB_WINDOW:
                w, tab = struct.unpack_from("<ii", p, 0); win[tab] = w
            elif cid == TAB_CLOSED:
                closed.add(struct.unpack_from("<i", p, 0)[0])
            elif cid == WINDOW_CLOSED:
                w = struct.unpack_from("<i", p, 0)[0]
                closed |= {t for t, tw in win.items() if tw == w}
        except struct.error:
            continue
    out = []
    for tab, n in navs.items():
        if tab in closed or not n: continue
        url = n.get(sel.get(tab, max(n)), n[max(n)])
        out.append(url)
    return out


if __name__ == "__main__":
    for u in open_tabs(os.path.expanduser(sys.argv[1] if len(sys.argv) > 1 else "~/.config/chromium/Default")): print(u)
