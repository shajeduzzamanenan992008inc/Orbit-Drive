# -*- coding: utf-8 -*-
"""
Omega Nexus Prime CLI  v5  [pip-install safe]
==========================================
  omega_nexus_prime          → app (no login, no access key)
  omega_nexus_prime reset    → same as omega_nexus_prime (kept for backward compatibility)
  omega_nexus_prime upgrade  → same as omega_nexus_prime (kept for backward compatibility)
  omega_nexus_prime install  → Windows startup ON + abhi background (mini orb) mein chalu
  omega_nexus_prime uninstall→ Windows startup OFF
  omega_nexus_prime status   → startup status
  omega_nexus_prime --background → window ke bina, sirf orb ke saath chalo
"""
import sys, os
from pathlib import Path

# Windows console/terminal codepage is often NOT UTF-8 (e.g. cp1252) -
# without this, the banner's box-drawing chars / emoji prints elsewhere
# in the app can raise UnicodeEncodeError and crash the launch.
for _stream in (sys.stdout, sys.stderr):
    try:
        _stream.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

# ── sys.path fix ─────────────────────────────────────────────────────────────
_here      = Path(__file__).resolve().parent      # .../site-packages/omega_nexus_prime/
_site_pkgs = _here.parent                          # .../site-packages/
for _p in [str(_site_pkgs), str(_here)]:
    if _p not in sys.path: sys.path.insert(0, _p)


def _color():
    try:
        from colorama import Fore, Style, init; init(autoreset=True); return Fore, Style
    except ImportError:
        class _N:
            def __getattr__(self,_): return ""
        c=_N(); return c,c

def show_banner():
    F,S = _color()
    print(f"""{F.MAGENTA}
==================================================
███╗   ███╗██╗   ██╗██████╗  █████╗
████╗ ████║╚██╗ ██╔╝██╔══██╗██╔══██╗
██╔████╔██║ ╚████╔╝ ██████╔╝███████║
██║╚██╔╝██║  ╚██╔╝  ██╔══██╗██╔══██║
██║ ╚═╝ ██║   ██║   ██║  ██║██║  ██║
╚═╝     ╚═╝   ╚═╝   ╚═╝  ╚═╝╚═╝  ╚═╝{S.RESET_ALL}
{F.CYAN}        Omega Nexus Prime AI ASSISTANT{S.RESET_ALL}
{F.GREEN}        by Vikash Kumar  @CodeNinjaVik{S.RESET_ALL}
{F.MAGENTA}=================================================={S.RESET_ALL}
""")

def _dirs():
    home=Path.home(); docs=home/"Documents"
    for d in [docs/"TITAN_Notes",docs/"TITAN_Recordings",docs/"TITAN_Wallpapers",
              docs/"TITAN_PDFs",home/"TITAN_Codes",home/"NEXUS_Downloads",
              Path(os.environ.get("APPDATA",str(home/"AppData"/"Roaming")))/"Omega Nexus Prime"]:
        try: d.mkdir(parents=True, exist_ok=True)
        except Exception: pass

def _run_app() -> int:
    try:
        from Main_normal import main as run_app
    except ImportError as e:
        print(f"[Omega Nexus Prime] ❌ Main_normal not found: {e}", file=sys.stderr)
        return 1
    try:
        run_app()
    except Exception as e:
        print(f"[Omega Nexus Prime] App error: {e}", file=sys.stderr)
        import traceback; traceback.print_exc(); return 1
    return 0

def _launch() -> int:
    from omega_nexus_prime.config import load_environment
    load_environment()
    _dirs()
    return _run_app()

def reset() -> int:
    show_banner()
    return _launch()

def upgrade() -> int:
    show_banner()
    return _launch()

def install_cmd() -> int:
    """`omega_nexus_prime install` — Windows startup ON + Omega Nexus Prime ko abhi background (orb) mein chalu karo."""
    try:
        import omega_nexus_prime_autostart as au
    except ImportError as e:
        print(f"[Omega Nexus Prime] autostart module nahi mila: {e}", file=sys.stderr)
        return 1
    ok = au.enable(True)
    print("[Omega Nexus Prime] ✅ Windows startup ON — PC start/restart par Omega Nexus Prime orb ke saath khud chalu hogi." if ok
          else "[Omega Nexus Prime] ❌ Startup ON nahi ho paya.")
    if ok:
        started = au.spawn_background()
        print("[Omega Nexus Prime] ✅ Omega Nexus Prime abhi background mein chalu ho gayi (screen par orb dikhega)." if started
              else "[Omega Nexus Prime] ⚠️  Abhi chalu nahi ho payi — `omega_nexus_prime` command se chalao.")
    return 0 if ok else 1


def uninstall_cmd() -> int:
    """`omega_nexus_prime uninstall` — Windows startup OFF."""
    try:
        import omega_nexus_prime_autostart as au
    except ImportError as e:
        print(f"[Omega Nexus Prime] autostart module nahi mila: {e}", file=sys.stderr)
        return 1
    ok = au.disable()
    print("[Omega Nexus Prime] Windows startup OFF." if ok else "[Omega Nexus Prime] ❌ Startup OFF nahi ho paya.")
    return 0 if ok else 1


def status_cmd() -> int:
    try:
        import omega_nexus_prime_autostart as au
        on = au.is_enabled()
        print(f"[Omega Nexus Prime] Windows startup: {'ON' if on else 'OFF'}")
        print(f"[Omega Nexus Prime] Registered command: {au.registered_command()}" if on else f"[Omega Nexus Prime] `omega_nexus_prime install` se ye command register hogi: {au.launch_command(True)}")
    except ImportError as e:
        print(f"[Omega Nexus Prime] autostart module nahi mila: {e}")
    return 0


def main() -> int:
    show_banner()
    if len(sys.argv) > 1:
        a = sys.argv[1].lower()
        if a in ("install", "setup", "--install-startup"): return install_cmd()
        if a in ("uninstall", "--uninstall-startup"):      return uninstall_cmd()
        if a == "status":                                  return status_cmd()
        if a in ("reset","upgrade","re-activate"): return reset()
    return _launch()          # `omega_nexus_prime --background` bhi yahin se: Main_normal flag padhta hai

if __name__ == "__main__":
    raise SystemExit(main())
