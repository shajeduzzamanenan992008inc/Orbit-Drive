# Orbit-Drive for Linux

The full Orbit-Drive desktop assistant (same UI as Windows) for Linux: Gemini Live voice conversation, 148+ languages,
camera vision, screen sharing, floating orb, system monitor, website studio and Linux system control.

## Install (Ubuntu / Debian)

```
sudo apt install -y pipx libportaudio2 libxcb-cursor0 libxkbcommon-x11-0 libxcb-icccm4 libxcb-image0 \
  libxcb-keysyms1 libxcb-render-util0 libxcb-xinerama0 libgl1 libpulse0 libasound2-plugins pulseaudio-utils tesseract-ocr scrot python3-tk xclip libnotify-bin playerctl brightnessctl wmctrl xdotool network-manager
pipx ensurepath
pipx install orbit-drive-linux
orbit-drive-linux
```

## Commands

| Command | What it does |
|---|---|
| `orbit-drive-linux` | Run Orbit-Drive (window + voice) |
| `orbit-drive-linux --background` | Run with only the floating orb |
| `orbit-drive-linux install` | Autostart at login (orb) and start now |
| `orbit-drive-linux uninstall` | Turn autostart off |
| `orbit-drive-linux status` | Version, autostart, display and audio status |
| `orbit-drive-linux deps` | Install the required system libraries (`sudo apt`) |
| `orbit-drive-linux update` | Update to the newest version |
| `orbit-drive-linux remove [--purge]` | Uninstall Orbit-Drive (`--purge` also deletes settings/data) |

Update: `pipx upgrade orbit-drive-linux` (or `orbit-drive-linux update`) - Remove: `orbit-drive-linux remove` (or `pipx uninstall orbit-drive-linux`)

## Run from the repository checkout

```bash
bash Start-OrbitDrive-Linux.sh          # from the repository root
# or directly:
cd linux/stage && python3 orbit_drive_linux_boot.py
```

## Build the Linux wheel

```bash
python3 linux/build_linux.py            # output: linux/dist/orbit-drive-linux-*.whl
pip install linux/dist/orbit-drive-linux-*.whl
```

First run asks for a free Gemini API key: https://aistudio.google.com/apikey

## What works on Linux

Voice chat, language selection, name, camera vision, screen share, orb, chat UI, open any installed app (from `.desktop` files),
Spotify search, media keys (`playerctl`), volume, brightness, lock/sleep/shutdown, clipboard, notifications, folders,
window management (`wmctrl`), web/YouTube/Google, notes, PDFs, QR codes, timers and more.

## Not available on Linux (yet)

Security mode and reading/replying to WhatsApp chats need Windows. Orbit-Drive answers honestly that they are not available.
Spotify opens the search; Linux does not allow auto-playing a track. WhatsApp send opens WhatsApp Web with your message filled in (you press Send).

Needs a desktop session (X11 or Wayland). On a server/SSH use the text version: `pipx install orbit-drive-termux`.
