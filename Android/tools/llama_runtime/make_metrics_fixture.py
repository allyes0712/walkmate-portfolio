#!/usr/bin/env python3
"""Generate a tiny random llama model for JNI metrics tests, never for quality/performance benchmarks."""
import argparse
from pathlib import Path
import sys
import numpy as np

parser = argparse.ArgumentParser()
parser.add_argument('--gguf-source', type=Path, required=True)
parser.add_argument('--output', type=Path, required=True)
args = parser.parse_args()
sys.path.insert(0, str(args.gguf_source / 'gguf-py'))
import gguf

args.output.parent.mkdir(parents=True, exist_ok=True)
writer = gguf.GGUFWriter(str(args.output), 'llama')
writer.add_name('chatagent-native-metrics-test-only')
writer.add_context_length(2048)
writer.add_embedding_length(32)
writer.add_feed_forward_length(64)
writer.add_block_count(1)
writer.add_head_count(4)
writer.add_head_count_kv(4)
writer.add_rope_dimension_count(8)
writer.add_layer_norm_rms_eps(1e-5)
writer.add_tokenizer_model('llama')
tokens = ['<unk>', '<s>', '</s>', '▁'] + [f'<0x{i:02X}>' for i in range(256)]
writer.add_token_list(tokens)
writer.add_token_scores([0.0] * len(tokens))
writer.add_token_types([2, 3, 3, 1] + [6] * 256)
writer.add_bos_token_id(1)
writer.add_eos_token_id(2)
writer.add_unk_token_id(0)
writer.add_add_bos_token(True)
rng = np.random.default_rng(42)
shapes = {
    'token_embd.weight': (len(tokens), 32), 'output.weight': (len(tokens), 32),
    'output_norm.weight': (32,), 'blk.0.attn_norm.weight': (32,),
    'blk.0.attn_q.weight': (32, 32), 'blk.0.attn_k.weight': (32, 32),
    'blk.0.attn_v.weight': (32, 32), 'blk.0.attn_output.weight': (32, 32),
    'blk.0.ffn_norm.weight': (32,), 'blk.0.ffn_gate.weight': (64, 32),
    'blk.0.ffn_up.weight': (64, 32), 'blk.0.ffn_down.weight': (32, 64),
}
for name, shape in shapes.items():
    data = np.ones(shape, dtype=np.float32) if len(shape) == 1 else rng.normal(0, 0.02, shape).astype(np.float32)
    writer.add_tensor(name, data)
writer.write_header_to_file()
writer.write_kv_data_to_file()
writer.write_tensors_to_file()
writer.close()
print(f'Wrote {args.output} ({args.output.stat().st_size} bytes)')
