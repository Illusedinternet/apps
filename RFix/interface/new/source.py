# -*- coding: utf-8 -*-
import os
import re
import sys
import stat
import random
import ctypes
import subprocess

try:
    import winreg
except ImportError:
    winreg = None

from textual.app import App, ComposeResult
from textual.containers import Container, Grid, VerticalScroll
from textual.widgets import Button, Header, Footer, Static, Label
from textual.screen import Screen

HOSTS_PATH = r"C:\Windows\System32\drivers\etc\hosts"
DOMAIN = "tr.rbxcdn.com"
DOMAINS = [
    "tr.rbxcdn.com",
    "images.rbxcdn.com",
    "static.rbxcdn.com",
    "css.rbxcdn.com",
    "js.rbxcdn.com",
    "t0.rbxcdn.com",
    "t1.rbxcdn.com",
    "t2.rbxcdn.com",
    "t3.rbxcdn.com",
    "t4.rbxcdn.com",
    "t5.rbxcdn.com",
    "t6.rbxcdn.com",
    "t7.rbxcdn.com",
    "c0.rbxcdn.com",
    "c1.rbxcdn.com",
    "c2.rbxcdn.com",
    "c3.rbxcdn.com",
    "c4.rbxcdn.com",
    "c5.rbxcdn.com",
    "c6.rbxcdn.com",
    "c7.rbxcdn.com",
]
DOMAINS_SET = set(d.lower() for d in DOMAINS)
PROXY_BYPASS_ENTRIES = ["*.rbxcdn.com"] + DOMAINS

RESOLVER = "9.9.9.9"
FALLBACK_RESOLVERS = [
    "9.9.9.9",
    "208.67.222.222",
    "208.67.220.220",
    "1.1.1.1",
    "8.8.8.8",
]

PROVIDERS = {
    "1": ("Amazon (old)", "18.65.39.105"),
    "2": ("Akamai (old)", "23.46.228.75"),
    "3": ("Amazon (new)", "18.66.233.57"),
    "4": ("Amazon (new #2)", "108.156.22.8"),
    "5": ("Amazon (new #3)", "108.139.29.46"),
    "6": ("Akamai (new)", "23.47.124.101"),
    "7": ("Akamai (new #2)", "23.47.124.78"),
    "8": ("Akamai (new #3)", "23.213.206.11"),
    "9": ("Akamai (new #4)", "23.213.206.41"),
    "10": ("Akamai (new #5)", "23.213.161.113"),
    "11": ("Akamai (new #6)", "2.20.245.170"),
    "12": ("Akamai (new #7)", "95.101.9.136"),
    "13": ("Akamai (new #8)", "104.117.77.104"),
}

IPV4_RE = re.compile(r"\b\d{1,3}(?:\.\d{1,3}){3}\b")
INET_SETTINGS_KEY = r"Software\Microsoft\Windows\CurrentVersion\Internet Settings"
INTERNET_OPTION_SETTINGS_CHANGED = 39
INTERNET_OPTION_REFRESH = 37


# ---------- Administrator privileges ----------

def is_admin() -> bool:
    try:
        return ctypes.windll.shell32.IsUserAnAdmin() != 0
    except Exception:
        return False


def ensure_admin():
    if is_admin():
        return
    params = " ".join(f'"{a}"' for a in sys.argv)
    result = ctypes.windll.shell32.ShellExecuteW(
        None, "runas", sys.executable, params, None, 1
    )
    if result > 32:
        sys.exit(0)
    sys.exit(1)


# ---------- System proxy bypass helpers (VPN with system proxy) ----------

def _notify_proxy_change():
    try:
        wininet = ctypes.windll.wininet
        wininet.InternetSetOptionW(None, INTERNET_OPTION_SETTINGS_CHANGED, None, 0)
        wininet.InternetSetOptionW(None, INTERNET_OPTION_REFRESH, None, 0)
    except Exception:
        pass


def _read_proxy_override():
    if winreg is None:
        return []
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, INET_SETTINGS_KEY, 0, winreg.KEY_READ) as key:
            val, _ = winreg.QueryValueEx(key, "ProxyOverride")
            return [item.strip() for item in str(val).split(";") if item.strip()]
    except FileNotFoundError:
        return []
    except Exception:
        return []


def _write_proxy_override(entries):
    if winreg is None:
        return False
    cleaned = []
    seen = set()
    for item in entries:
        item = item.strip()
        if not item:
            continue
        low = item.lower()
        if low not in seen:
            seen.add(low)
            cleaned.append(item)
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, INET_SETTINGS_KEY, 0, winreg.KEY_SET_VALUE) as key:
            winreg.SetValueEx(key, "ProxyOverride", 0, winreg.REG_SZ, ";".join(cleaned))
        _notify_proxy_change()
        return True
    except Exception:
        return False


def is_system_proxy_enabled() -> bool:
    if winreg is None:
        return False
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, INET_SETTINGS_KEY, 0, winreg.KEY_READ) as key:
            enabled, _ = winreg.QueryValueEx(key, "ProxyEnable")
            return int(enabled) == 1
    except Exception:
        return False


def is_proxy_bypass_active() -> bool:
    current = {item.lower() for item in _read_proxy_override()}
    return "*.rbxcdn.com" in current or DOMAIN.lower() in current


def _update_winhttp_bypass(add: bool):
    """If WinHTTP proxy is configured, update its bypass list without touching direct mode."""
    try:
        res = subprocess.run(
            ["netsh", "winhttp", "show", "proxy"],
            capture_output=True, timeout=10,
            creationflags=0x08000000,
        )
        out = res.stdout.decode(errors="replace")
        if "Direct access" in out or "Прямой доступ" in out:
            return
        proxy_match = re.search(r"Proxy Server\(s\)\s*:\s*(.+)|Прокси-сервер(?:\(ы\))?\s*:\s*(.+)", out, re.I)
        if not proxy_match:
            return
        proxy_server = (proxy_match.group(1) or proxy_match.group(2) or "").strip()
        if not proxy_server or "(" in proxy_server:
            return
        bypass_match = re.search(r"Bypass List\s*:\s*(.+)|Список обхода\s*:\s*(.+)", out, re.I)
        raw_bypass = (bypass_match.group(1) or bypass_match.group(2) or "").strip() if bypass_match else ""
        if raw_bypass.lower().startswith(("(none)", "(нет)", "none", "нет")):
            items = []
        else:
            items = [x.strip() for x in raw_bypass.split(";") if x.strip()]

        target_set = {x.lower() for x in PROXY_BYPASS_ENTRIES}
        if add:
            existing_low = {x.lower() for x in items}
            for entry in PROXY_BYPASS_ENTRIES:
                if entry.lower() not in existing_low:
                    items.append(entry)
                    existing_low.add(entry.lower())
        else:
            items = [x for x in items if x.lower() not in target_set]

        cmd = ["netsh", "winhttp", "set", "proxy", f"proxy-server={proxy_server}"]
        if items:
            cmd.append(f"bypass-list={';'.join(items)}")
        subprocess.run(
            cmd,
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
            timeout=10, creationflags=0x08000000,
        )
    except Exception:
        pass


def add_proxy_bypass() -> bool:
    entries = _read_proxy_override()
    existing_low = {e.lower() for e in entries}
    for item in PROXY_BYPASS_ENTRIES:
        if item.lower() not in existing_low:
            entries.append(item)
            existing_low.add(item.lower())
    ok = _write_proxy_override(entries)
    _update_winhttp_bypass(add=True)
    return ok


def remove_proxy_bypass() -> bool:
    entries = _read_proxy_override()
    target_set = {x.lower() for x in PROXY_BYPASS_ENTRIES}
    new_entries = [e for e in entries if e.lower() not in target_set]
    ok = True
    if len(new_entries) != len(entries):
        ok = _write_proxy_override(new_entries)
    _update_winhttp_bypass(add=False)
    return ok


# ---------- Hosts file helpers ----------

def read_lines():
    with open(HOSTS_PATH, "r", encoding="utf-8", errors="surrogateescape", newline="") as f:
        return f.readlines()


def write_lines(lines):
    if not os.access(HOSTS_PATH, os.W_OK):
        os.chmod(HOSTS_PATH, stat.S_IWRITE)
    with open(HOSTS_PATH, "w", encoding="utf-8", errors="surrogateescape", newline="") as f:
        f.writelines(lines)


def _line_matches_domains(line: str) -> bool:
    stripped = line.split("#", 1)[0].strip()
    if not stripped:
        return False
    parts = stripped.split()
    if len(parts) < 2:
        return False
    return any(tok.lower() in DOMAINS_SET for tok in parts[1:])


def get_entry():
    try:
        main_line = None
        count = 0
        for line in read_lines():
            if _line_matches_domains(line):
                count += 1
                stripped = line.split("#", 1)[0].strip()
                parts = stripped.split()
                if any(tok.lower() == DOMAIN.lower() for tok in parts[1:]):
                    main_line = line.strip()
        if main_line:
            return f"{main_line} ({count}/{len(DOMAINS)} domains)"
        if count > 0:
            return f"{count}/{len(DOMAINS)} domains active"
    except Exception:
        pass
    return None


def set_entry(ip):
    lines = read_lines()
    eol = "\r\n" if (lines and lines[-1].endswith("\r\n")) else "\n"
    new_lines = [line for line in lines if not _line_matches_domains(line)]
    if new_lines and not new_lines[-1].endswith(("\n", "\r")):
        new_lines[-1] += eol
    for domain in DOMAINS:
        new_lines.append(f"{ip} {domain}{eol}")
    write_lines(new_lines)
    add_proxy_bypass()
    flush_dns()


def remove_entries():
    lines = read_lines()
    new_lines = [line for line in lines if not _line_matches_domains(line)]
    removed_hosts = len(lines) - len(new_lines)
    if removed_hosts > 0:
        write_lines(new_lines)
    remove_proxy_bypass()
    flush_dns()
    return removed_hosts


def flush_dns():
    try:
        subprocess.run(
            ["ipconfig", "/flushdns"],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
            creationflags=0x08000000,
        )
    except Exception:
        pass


def _is_valid_public_ipv4(ip: str, resolver: str) -> bool:
    if ip == resolver:
        return False
    parts = ip.split(".")
    if len(parts) != 4:
        return False
    try:
        nums = [int(p) for p in parts]
    except ValueError:
        return False
    if any(n < 0 or n > 255 for n in nums):
        return False
    if nums[0] in (0, 127, 10) or (nums[0] == 192 and nums[1] == 168) or (nums[0] == 172 and 16 <= nums[1] <= 31):
        return False
    return True


def resolve_ips():
    for resolver in FALLBACK_RESOLVERS:
        try:
            result = subprocess.run(
                ["nslookup", DOMAIN, resolver],
                capture_output=True, timeout=15,
                creationflags=0x08000000,
            )
            output = result.stdout.decode(errors="replace") + "\n" + result.stderr.decode(errors="replace")
        except Exception:
            continue

        ips = []
        for ip in IPV4_RE.findall(output):
            if _is_valid_public_ipv4(ip, resolver) and ip not in ips:
                ips.append(ip)
        if ips:
            return ips
    return []


# ---------- Textual UI Sub-screens & Dialogs ----------

class MessageScreen(Screen):
    """Центрированное модальное окно для сообщений."""

    CSS = """
    MessageScreen {
        align: center middle;
        background: rgba(0, 0, 0, 0.6);
    }
    #msg-container {
        width: 64;
        height: auto;
        background: #161b22;
        border: solid #388bfd;
        padding: 2;
        align: center middle;
    }
    #msg-title {
        text-style: bold;
        color: #58a6ff;
        margin-bottom: 1;
        text-align: center;
        width: 100%;
    }
    #msg-content {
        margin-bottom: 2;
        text-align: center;
        width: 100%;
    }
    Button {
        width: 100%;
        margin-top: 1;
    }
    """

    def __init__(self, title: str, message: str):
        super().__init__()
        self.dialog_title = title
        self.message = message

    def compose(self) -> ComposeResult:
        with Container(id="msg-container"):
            yield Label(self.dialog_title, id="msg-title")
            yield Static(self.message, id="msg-content")
            yield Button("OK", id="btn-ok", variant="primary")

    def on_button_pressed(self, event: Button.Pressed) -> None:
        if event.button.id == "btn-ok":
            self.app.pop_screen()


class ProviderScreen(Screen):
    """Подменю выбора провайдера / Best IP."""

    CSS = """
    ProviderScreen {
        align: center middle;
        background: rgba(0, 0, 0, 0.6);
    }
    #prov-container {
        width: 64;
        height: auto;
        max-height: 85%;
        background: #161b22;
        border: solid #bb8009;
        padding: 2;
        align: center middle;
    }
    #prov-title {
        text-style: bold;
        color: #bb8009;
        margin-bottom: 1;
        text-align: center;
        width: 100%;
    }
    #prov-scroll {
        height: auto;
        max-height: 18;
        width: 100%;
    }
    Button {
        width: 100%;
        margin-top: 1;
    }
    """

    def compose(self) -> ComposeResult:
        with Container(id="prov-container"):
            yield Label("Select Provider / IP Source", id="prov-title")
            with VerticalScroll(id="prov-scroll"):
                for key, (name, ip) in PROVIDERS.items():
                    yield Button(f"{key}. {name} ({ip})", id=f"prov-{key}", variant="warning")
                yield Button("Auto. Best IP (Auto nslookup)", id="prov-best", variant="success")
            yield Button("Back", id="prov-back", variant="error")

    def on_button_pressed(self, event: Button.Pressed) -> None:
        btn_id = event.button.id or ""
        if btn_id.startswith("prov-") and btn_id != "prov-best" and btn_id != "prov-back":
            key = btn_id.replace("prov-", "", 1)
            if key in PROVIDERS:
                self.app.current_name, self.app.current_ip = PROVIDERS[key]
                self._apply_provider()
        elif btn_id == "prov-best":
            ips = resolve_ips()
            if not ips:
                msg = "[X] No addresses were returned by nslookup."
                self.app.pop_screen()
                self.app.push_screen(MessageScreen("Best IP Error", msg))
                return
            best = random.choice(ips)
            self.app.current_name = "Best IP (auto)"
            self.app.current_ip = best
            self._apply_provider()
        else:
            self.app.pop_screen()

    def _apply_provider(self):
        try:
            set_entry(self.app.current_ip)
            bypass = "ON" if is_proxy_bypass_active() else "OFF"
            msg = (
                f"[+] Provider set to: {self.app.current_name}\n"
                f"[+] IP applied: {self.app.current_ip} ({len(DOMAINS)} domains)\n"
                f"[+] VPN System Proxy Bypass: {bypass}"
            )
        except Exception as e:
            msg = f"[X] Error: {e}"

        self.app.pop_screen()
        self.app.update_status()
        self.app.push_screen(MessageScreen("Provider Updated", msg))


# ---------- Main Application Screen ----------

class RobloxHostsApp(App):
    def __init__(self):
        super().__init__()
        self.current_ip = PROVIDERS["1"][1]
        self.current_name = PROVIDERS["1"][0]

    CSS = """
    Screen {
        background: #0d1117;
        color: #c9d1d9;
    }

    #header-box {
        dock: top;
        height: 5;
        content-align: center middle;
        background: #161b22;
        border-bottom: solid #30363d;
        color: #58a6ff;
        text-style: bold;
        text-align: center;
    }

    #main-container {
        align: center middle;
        padding: 2;
    }

    Grid {
        grid-size: 2 3;
        grid-gutter: 2 2;
        max-width: 80;
        max-height: 25;
        border: solid #388bfd;
        padding: 2;
        background: #161b22;
    }

    Button {
        width: 100%;
        height: 3;
        text-style: bold;
    }
    """

    def compose(self) -> ComposeResult:
        yield Header(show_clock=True)
        yield Static(self._get_status_text(), id="header-box")

        with Container(id="main-container"):
            with Grid():
                yield Button("1. Fix Roblox Images", id="btn-fix", variant="success")
                yield Button("2. Remove Link", id="btn-remove", variant="error")
                yield Button("3. Open Hosts", id="btn-hosts", variant="primary")
                yield Button("4. Provider / Best IP", id="btn-provider", variant="warning")
                yield Button("5. Quick Best IP", id="btn-generate", variant="primary")
                yield Button("6. About", id="btn-about", variant="default")
        yield Footer()

    def _get_status_text(self) -> str:
        entry = get_entry()
        proxy_state = "ON" if is_system_proxy_enabled() else "OFF"
        bypass_state = "ON" if is_proxy_bypass_active() else "OFF"
        return (
            f"Roblox Hosts Tool — Active IP: {self.current_ip} ({self.current_name})\n"
            f"Hosts Entry: {entry if entry else 'none'} | SysProxy: {proxy_state} | Bypass: {bypass_state}"
        )

    def update_status(self):
        header_widget = self.query_one("#header-box", Static)
        header_widget.update(self._get_status_text())

    def on_button_pressed(self, event: Button.Pressed) -> None:
        btn_id = event.button.id

        if btn_id == "btn-fix":
            try:
                set_entry(self.current_ip)
                bypass = "ON" if is_proxy_bypass_active() else "OFF"
                msg = (
                    f"[+] Hosts updated with {len(DOMAINS)} Roblox CDN domains.\n"
                    f"[+] IP applied: {self.current_ip} ({self.current_name})\n"
                    f"[+] VPN System Proxy Bypass: {bypass}"
                )
            except Exception as e:
                msg = f"[X] Error: {e}"
            self.update_status()
            self.push_screen(MessageScreen("Fix Roblox Images", msg))

        elif btn_id == "btn-remove":
            try:
                removed = remove_entries()
                if removed == 0:
                    msg = "[!] No Roblox CDN entries found in hosts.\n[+] Proxy bypass rules cleaned."
                else:
                    msg = f"[+] Removed {removed} Roblox CDN entries from hosts.\n[+] Proxy bypass rules cleaned."
            except Exception as e:
                msg = f"[X] Error: {e}"
            self.update_status()
            self.push_screen(MessageScreen("Remove Link", msg))

        elif btn_id == "btn-hosts":
            try:
                ctypes.windll.shell32.ShellExecuteW(
                    None, "runas", "notepad.exe", f'"{HOSTS_PATH}"', None, 1
                )
                msg = "[+] Notepad opened as administrator."
            except Exception as e:
                msg = f"[X] Failed to open Notepad: {e}"
            self.push_screen(MessageScreen("Open Hosts File", msg))

        elif btn_id == "btn-provider":
            self.push_screen(ProviderScreen())

        elif btn_id == "btn-generate":
            ips = resolve_ips()
            if not ips:
                msg = "[X] No addresses were returned by nslookup."
            else:
                best = random.choice(ips)
                self.current_ip = best
                self.current_name = "Best IP (auto)"
                try:
                    set_entry(best)
                    bypass = "ON" if is_proxy_bypass_active() else "OFF"
                    msg = (
                        f"[+] Found {len(ips)} IPs.\n"
                        f"Picked & applied best IP: {best} ({len(DOMAINS)} domains)\n"
                        f"[+] VPN System Proxy Bypass: {bypass}"
                    )
                except Exception as e:
                    msg = f"[X] Error applying IP: {e}"
            self.update_status()
            self.push_screen(MessageScreen("Generate Best IP", msg))

        elif btn_id == "btn-about":
            about_text = (
                "Roblox Hosts Tool (Textual TUI)\n"
                "Done by illusedinternet\n"
                "https://github.com/Illusedinternet"
                "thanks to https://github.com/lexabrizhedstruykami for update, and new ip's"
            )
            self.push_screen(MessageScreen("About", about_text))


if __name__ == "__main__":
    ensure_admin()
    app = RobloxHostsApp()
    app.run()