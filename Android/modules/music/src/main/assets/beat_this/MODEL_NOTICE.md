# Beat This! model notice

- Model: Beat This! `small0`
- Upstream version: `CPJKU/beat_this` v1.1.0
- Source: https://github.com/CPJKU/beat_this
- Checkpoint: `small0.ckpt`
- Checkpoint SHA-256: `6074be2c4d490c5f6101fcc374a1ec72ae93456e23bb6019783b849f5dc7d47b`
- Exported ONNX SHA-256: `5de10d35f8b3145162e3863fd4235e4fff7eb398658221c1d61e2ec7ff44a79e`
- ONNX opset: 17
- Paper: *Beat This! Accurate Beat Tracking Without DBN Postprocessing*, ISMIR 2024
- Copyright: Institute of Computational Perception, JKU Linz, Austria
- License: MIT; see `LICENSE-BEAT-THIS.txt`

The packaged ONNX graph was exported locally from the official checkpoint. It
accepts a fixed `[1, 1500, 128]` Beat This log-mel chunk and returns framewise
`beat` and `downbeat` logits. Captured audio and PCM are never packaged or saved.
