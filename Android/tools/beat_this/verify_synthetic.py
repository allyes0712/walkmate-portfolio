#!/usr/bin/env python3
"""Smoke-test the exported model with steady synthetic kick pulses."""

from __future__ import annotations

import argparse
import pathlib

import numpy as np
import onnxruntime as ort
import torch
import torchaudio


SAMPLE_RATE = 22_050
CHUNK_FRAMES = 1_500
BORDER_FRAMES = 6
FPS = 50.0


def log_mel(signal: np.ndarray) -> np.ndarray:
    transform = torchaudio.transforms.MelSpectrogram(
        sample_rate=SAMPLE_RATE,
        n_fft=1_024,
        hop_length=441,
        f_min=30,
        f_max=11_000,
        n_mels=128,
        mel_scale="slaney",
        normalized="frame_length",
        power=1,
    )
    value = transform(torch.from_numpy(signal)).T
    return torch.log1p(1_000 * value).numpy().astype(np.float32)


def chunk_starts(frame_count: int) -> list[int]:
    stride = CHUNK_FRAMES - 2 * BORDER_FRAMES
    starts = list(range(-BORDER_FRAMES, frame_count - BORDER_FRAMES, stride))
    if frame_count > stride:
        starts[-1] = frame_count - (CHUNK_FRAMES - BORDER_FRAMES)
    return list(dict.fromkeys(starts))


def infer(session: ort.InferenceSession, spectrogram: np.ndarray) -> np.ndarray:
    logits = np.full(len(spectrogram), -1_000, dtype=np.float32)
    for start in reversed(chunk_starts(len(spectrogram))):
        chunk = np.zeros((1, CHUNK_FRAMES, 128), dtype=np.float32)
        source_start = max(start, 0)
        source_end = min(start + CHUNK_FRAMES, len(spectrogram))
        local_start = source_start - start
        chunk[0, local_start : local_start + source_end - source_start] = spectrogram[
            source_start:source_end
        ]
        beat = session.run(["beat"], {"input_spectrogram": chunk})[0][0]
        for local in range(BORDER_FRAMES, CHUNK_FRAMES - BORDER_FRAMES):
            destination = start + local
            if 0 <= destination < len(logits):
                logits[destination] = beat[local]
    return logits


def pick_beats(logits: np.ndarray) -> np.ndarray:
    frames = []
    for frame, value in enumerate(logits):
        start = max(0, frame - 3)
        end = min(len(logits), frame + 4)
        if value > 0 and value >= np.max(logits[start:end]):
            frames.append(frame)
    return np.asarray(frames, dtype=np.float32) / FPS


def synthesize(bpm: float, seconds: int = 60) -> np.ndarray:
    signal = np.zeros(seconds * SAMPLE_RATE, dtype=np.float32)
    beat_period = 60.0 / bpm
    pulse_size = int(0.08 * SAMPLE_RATE)
    time = np.arange(pulse_size, dtype=np.float32) / SAMPLE_RATE
    pulse = np.sin(2 * np.pi * 70 * time) * np.exp(-time * 45)
    for beat_time in np.arange(0.5, seconds - 0.1, beat_period):
        start = int(beat_time * SAMPLE_RATE)
        signal[start : start + pulse_size] += pulse
    return signal


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("model", type=pathlib.Path)
    args = parser.parse_args()
    session = ort.InferenceSession(str(args.model), providers=["CPUExecutionProvider"])
    for expected in (50.0, 100.0, 150.0):
        beats = pick_beats(infer(session, log_mel(synthesize(expected))))
        intervals = np.diff(beats)
        valid = intervals[(intervals >= 0.25) & (intervals <= 1.5)]
        estimated = 60.0 / np.median(valid) if len(valid) >= 5 else None
        print(f"expected={expected:.1f} detected_beats={len(beats)} estimated={estimated}")


if __name__ == "__main__":
    main()
