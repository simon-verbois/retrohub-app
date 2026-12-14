#!/usr/bin/env python3
"""Generate the menu navigation sounds (app/src/main/res/raw/nav_*.wav).

Handheld-console blips in the app's pixel identity: narrow pulse waves (the NES sound chip's 12.5 %
and 25 % duties), a very short attack and a quick exponential decay, then a light low-pass so nothing
is harsh. Original work of the project, nothing sampled. Needs numpy.

    python3 scripts/gen-sounds.py            # write the WAV files
    python3 scripts/gen-sounds.py --preview  # also write a spectrogram sheet next to them (needs ffmpeg)
"""
import argparse
import math
import struct
import subprocess
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'app/src/main/res/raw'
RATE = 32000


def note(name):
    """Frequency of a note such as 'E6' (A4 = 440 Hz)."""
    names = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}
    n = names[name[0]]
    rest = name[1:]
    if rest.startswith('#'):
        n += 1
        rest = rest[1:]
    return 440.0 * 2 ** ((n - 9 + 12 * (int(rest) - 4)) / 12)


def pulse(freq, duration, duty, glide_to=None):
    """Pulse wave, optionally gliding from freq to glide_to, with 4x oversampling to avoid aliasing."""
    n = int(RATE * duration)
    t = np.arange(n * 4) / (RATE * 4)
    f = np.full_like(t, freq) if glide_to is None else freq * (glide_to / freq) ** (t / duration)
    phase = np.cumsum(f) / (RATE * 4)
    wave_ = np.where((phase % 1.0) < duty, 1.0, -1.0)
    # Box average = crude decimation filter.
    return wave_.reshape(n, 4).mean(axis=1)


def envelope(n, attack=0.002, decay=0.035):
    t = np.arange(n) / RATE
    env = np.exp(-t / decay)
    env *= np.minimum(1.0, t / attack)
    # Fade the last 4 ms to zero: no click at the end.
    tail = int(RATE * 0.004)
    env[-tail:] *= np.linspace(1, 0, tail)
    return env


def blip(freq, duration, duty=0.25, decay=0.035, gain=1.0, glide_to=None):
    sig = pulse(freq, duration, duty, glide_to)
    return sig * envelope(len(sig), decay=decay) * gain


def sequence(parts, gap=0.0):
    pad = np.zeros(int(RATE * gap))
    out = []
    for part in parts:
        out += [part, pad]
    return np.concatenate(out)


def mix(*tracks):
    size = max(len(t) for t in tracks)
    out = np.zeros(size)
    for t in tracks:
        out[:len(t)] += t
    return out


def lowpass(sig, cutoff=7000.0):
    a = math.exp(-2 * math.pi * cutoff / RATE)
    out = np.empty_like(sig)
    acc = 0.0
    for i, x in enumerate(sig):
        acc = (1 - a) * x + a * acc
        out[i] = acc
    return out


def finish(sig, peak):
    sig = lowpass(sig)
    return sig / max(1e-9, np.abs(sig).max()) * peak


SOUNDS = {
    # Focus moves: a tiny, bright tick. Heard dozens of times, so short and quiet.
    'nav_move': lambda: finish(blip(note('E6'), 0.040, duty=0.125, decay=0.012), 0.28),
    # Confirm: rising two-note "spark", with a faint octave sparkle on the second note.
    'nav_confirm': lambda: finish(mix(
        sequence([blip(note('E6'), 0.050, 0.25, 0.060), blip(note('B6'), 0.130, 0.25, 0.060)]),
        np.concatenate([np.zeros(int(RATE * 0.050)), blip(note('B7'), 0.100, 0.125, 0.030, 0.30)]),
    ), 0.50),
    # Back: the same two notes falling, softer and rounder (50 % duty is hollow, not bright).
    'nav_back': lambda: finish(sequence([blip(note('B5'), 0.045, 0.5, 0.050), blip(note('E5'), 0.110, 0.5, 0.055)]), 0.42),
    # Next / previous tab (RB / LB): a short upward or downward pitch slide.
    'nav_tab_next': lambda: finish(blip(note('G5'), 0.075, 0.25, 0.070, glide_to=note('G6')), 0.40),
    'nav_tab_prev': lambda: finish(blip(note('G6'), 0.075, 0.25, 0.070, glide_to=note('G5')), 0.40),
}


def write_wav(path, sig):
    pcm = np.clip(sig, -1, 1)
    data = struct.pack('<%dh' % len(pcm), *(int(x * 32767) for x in pcm))
    with wave.open(str(path), 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(data)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--preview', action='store_true')
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    for name, make in SOUNDS.items():
        path = OUT / f'{name}.wav'
        write_wav(path, make())
        print(f'{path.relative_to(ROOT)}  {path.stat().st_size} bytes')
        if args.preview:
            png = Path('/tmp') / f'{name}.png'
            subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', str(path), '-lavfi', 'showspectrumpic=s=480x240', str(png)], check=True)
            print(f'  spectrogram: {png}')


if __name__ == '__main__':
    main()
