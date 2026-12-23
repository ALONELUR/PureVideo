#!/bin/zsh
set -eu
cd "${0:a:h}"
export ROOT="${ROOT:-$(cd "${0:a:h}/../.." && pwd)}"
# Run locally on macOS with ffmpeg, uv and the project source assets.
uv venv --python 3.12 .venv
source .venv/bin/activate
uv pip install opencv-python-headless==5.1.0.95 numpy==2.5.5 scipy==1.18.1 pillow==13.0.0 soundfile==0.14.0 resvg-py==0.5.0
python correct.py
python run.py
python add.py
python full.py
bash encode.sh
python sample.py
python gallery.py
