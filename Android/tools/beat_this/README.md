# Beat This! ONNX export

The Android test feature uses the official Beat This! `small0` checkpoint. The
checkpoint is not committed; only the verified ONNX export is packaged.

Source version: `CPJKU/beat_this` tag `v1.1.0`

```bash
git clone --branch v1.1.0 https://github.com/CPJKU/beat_this.git /tmp/beat_this
curl -fL \
  https://cloud.cp.jku.at/public.php/dav/files/7ik4RrBKTS273gp/small0.ckpt \
  -o /tmp/small0.ckpt

python tools/beat_this/export_to_onnx.py \
  --source /tmp/beat_this \
  --checkpoint /tmp/small0.ckpt \
  --output app/src/main/assets/beat_this/beat_this_small0.onnx
```

The script checks the known checkpoint SHA-256 and compares both ONNX outputs
against PyTorch before accepting the generated model.

An optional smoke test uses the official torchaudio frontend and steady
50/100/150 BPM kick pulses:

```bash
python -m pip install -r tools/beat_this/requirements-verify.txt
python tools/beat_this/verify_synthetic.py \
  app/src/main/assets/beat_this/beat_this_small0.onnx
```
