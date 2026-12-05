#!/usr/bin/env python3
"""Export an official Beat This! checkpoint to a fixed-chunk ONNX graph.

The Android pipeline computes the upstream log-mel frontend itself. Keeping the
frontend outside the graph avoids relying on mobile STFT operators and leaves a
small, explicit model contract: [1, 1500, 128] -> two [1, 1500] logits tensors.
"""

from __future__ import annotations

import argparse
import hashlib
import inspect
import pathlib
import sys

import numpy as np
import onnx
import onnxruntime as ort
import torch


EXPECTED_SMALL0_SHA256 = (
    "6074be2c4d490c5f6101fcc374a1ec72ae93456e23bb6019783b849f5dc7d47b"
)
CHUNK_FRAMES = 1500
MEL_BINS = 128


class OnnxOutputWrapper(torch.nn.Module):
    def __init__(self, model: torch.nn.Module):
        super().__init__()
        self.model = model

    def forward(self, input_spectrogram: torch.Tensor):
        output = self.model(input_spectrogram)
        return output["beat"], output["downbeat"]


def sha256(path: pathlib.Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        while block := stream.read(1024 * 1024):
            digest.update(block)
    return digest.hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=pathlib.Path, required=True)
    parser.add_argument("--checkpoint", type=pathlib.Path, required=True)
    parser.add_argument("--output", type=pathlib.Path, required=True)
    parser.add_argument("--allow-checkpoint-hash-mismatch", action="store_true")
    args = parser.parse_args()

    checkpoint_hash = sha256(args.checkpoint)
    if (
        checkpoint_hash != EXPECTED_SMALL0_SHA256
        and not args.allow_checkpoint_hash_mismatch
    ):
        raise SystemExit(
            "Unexpected small0 checkpoint SHA-256: "
            f"{checkpoint_hash} (expected {EXPECTED_SMALL0_SHA256})"
        )

    sys.path.insert(0, str(args.source.resolve()))
    from beat_this.model.beat_tracker import BeatThis
    from beat_this.utils import replace_state_dict_key

    checkpoint = torch.load(args.checkpoint, map_location="cpu", weights_only=True)
    constructor_keys = set(inspect.signature(BeatThis).parameters)
    hyper_parameters = {
        key: value
        for key, value in checkpoint["hyper_parameters"].items()
        if key in constructor_keys
    }
    model = BeatThis(**hyper_parameters)
    state_dict = replace_state_dict_key(checkpoint["state_dict"], "model.", "")
    model.load_state_dict(state_dict)
    wrapped = OnnxOutputWrapper(model.eval())

    # A fixed 30-second chunk is the upstream inference size and avoids fragile
    # dynamic transformer shapes on Android. Short final chunks are zero-padded.
    torch.manual_seed(20260909)
    sample = torch.randn(1, CHUNK_FRAMES, MEL_BINS, dtype=torch.float32)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with torch.inference_mode():
        expected_beat, expected_downbeat = wrapped(sample)
        torch.onnx.export(
            wrapped,
            (sample,),
            args.output,
            input_names=["input_spectrogram"],
            output_names=["beat", "downbeat"],
            opset_version=17,
            do_constant_folding=True,
            dynamo=False,
        )

    onnx_model = onnx.load(args.output)
    onnx.checker.check_model(onnx_model)
    session = ort.InferenceSession(str(args.output), providers=["CPUExecutionProvider"])
    actual_beat, actual_downbeat = session.run(
        ["beat", "downbeat"],
        {"input_spectrogram": sample.numpy()},
    )
    beat_error = float(
        np.max(np.abs(expected_beat.numpy() - np.asarray(actual_beat)))
    )
    downbeat_error = float(
        np.max(np.abs(expected_downbeat.numpy() - np.asarray(actual_downbeat)))
    )
    tolerance = 2e-4
    if max(beat_error, downbeat_error) > tolerance:
        raise SystemExit(
            "ONNX parity failed: "
            f"beat_max_abs_error={beat_error}, "
            f"downbeat_max_abs_error={downbeat_error}"
        )

    print(f"checkpoint_sha256={checkpoint_hash}")
    print(f"onnx_sha256={sha256(args.output)}")
    print(f"onnx_bytes={args.output.stat().st_size}")
    print(f"beat_max_abs_error={beat_error}")
    print(f"downbeat_max_abs_error={downbeat_error}")


if __name__ == "__main__":
    main()
