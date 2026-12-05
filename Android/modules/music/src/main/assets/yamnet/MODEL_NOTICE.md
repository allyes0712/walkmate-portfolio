# Google YAMNet model notice

- Model: Google YAMNet, TFLite `classification-tflite`, version 1
- Publisher: Google
- Published: 2020-10-06
- Source: https://www.kaggle.com/models/google/yamnet/tfLite/classification-tflite/1
- Upstream source and labels: https://github.com/tensorflow/models/tree/master/research/audioset/yamnet
- License: Apache License 2.0. The full upstream license is included as
  `LICENSE-TENSORFLOW-MODELS.txt` in this directory.
- Model SHA-256: `10c95ea3eb9a7bb4cb8bddf6feb023250381008177ac162ce169694d05c317de`
- Label map SHA-256: `cdf24d193e196d9e95912a2667051ae203e92a2ba09449218ccb40ef787c6df2`

The downloaded FlatBuffer was inspected before integration. Its concrete tensor
contract is:

- Input 0: `waveform_binary`, float32 `[15600]`, 16 kHz mono waveform in
  `[-1.0, 1.0]`
- Output 0: `tower0/network/layer32/final_output`, float32 `[1, 521]`
- Labels: `yamnet_class_map.csv`, indices 0 through 520

This waveform model performs its own STFT/mel feature extraction. The app does
not compute or feed a second mel spectrogram.
