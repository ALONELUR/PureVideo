# PureVideo Promo Studio

Procedural editing pipeline for PureVideo's **60 fps · 124 BPM** website/community promo film (`master.mp4` / `web.mp4`) and product gallery captures (`screens/*.webp`).

## Pipeline Overview

| File | Role |
| --- | --- |
| `render.sh` | End-to-end orchestration script: derives repository `ROOT`, creates `.venv` via `uv`, and runs every stage |
| `correct.py` | Perspective-corrects the raw ambient-glow capture (`inputs/original.mp4`) into `fixed.mp4` |
| `run.py` + `film.py` | Parallel 60 fps 124 BPM frame renderer producing `seg*.mp4` from UI captures (`names`) and `inputs/atlantis.mp4` |
| `add.py` | Renders the high-tempo driving insert (`cars.mp4`) from `inputs/turbo.mp4` |
| `full.py` | Synthesizes the synchronized 124 BPM electronic soundtrack (`music.wav`, 48 kHz 24-bit PCM) |
| `encode.sh` | Concatenates `segments` + `music.wav` into `master.mp4` and two-pass BT.709 `web.mp4` |
| `sample.py` | Exports poster stills (`poster.webp`, `photon.webp`) and QA contact sheets |
| `gallery.py` | Renders front-on perspective-corrected website gallery frames into `screens/*.webp` |
| `audit.py` | Optional post-render verification (faststart `moov`, exact A/V sync, 60 fps PTS monotonicity, frame/black/duplicate counts) |

## Prerequisites

- **macOS** (uses system `PingFang.ttc` and `HelveticaNeue.ttc` for CJK/Latin typography)
- [`ffmpeg`](https://ffmpeg.org/) & `ffprobe` on `PATH`
- [`uv`](https://docs.astral.sh/uv/) (provisions Python 3.12 and pinned packages in `.venv/`)

## Local Input Assets

Large raw headset recordings and intermediate media are excluded via root `.gitignore`. Before running locally, place the three raw recordings inside `inputs/` (the scripts also fall back to the current directory if present there):

- `inputs/original.mp4` — ambient photon-glow screen capture (consumed by `correct.py`)
- `inputs/atlantis.mp4` — 3D MVC underwater cinema capture (consumed by `film.py`)
- `inputs/turbo.mp4` — high-motion HDR driving capture (consumed by `add.py`)

`film.py` and `gallery.py` also read repository-relative UI screenshots listed in `names` (resolved against `ROOT`, which defaults to the repository root `../..`).

## Usage

```bash
cd website/promo-studio
./render.sh

# Optional A/V and frame-integrity check
source .venv/bin/activate
python audit.py
```

Generated outputs (`master.mp4`, `web.mp4`, `music.wav`, `screens/*.webp`, `poster.webp`, `photon.webp`, etc.) stay local and gitignored until selectively copied into `website/public/assets/`.
