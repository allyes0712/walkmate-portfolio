#!/usr/bin/env python3
"""Rebuild the pinned native libraries while retaining the installed Kotlin API."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import zipfile

LLAMA_COMMIT = 'c479922ac520a08969b4c1dc154d7bbb3c386d85'
BRIDGE_COMMIT = 'c292c068bdd258203dd41fc6d0f08578eddd59f3'
ROOT = Path(__file__).resolve().parents[2]

def run(*args, **kwargs):
    subprocess.run([str(x) for x in args], check=True, **kwargs)

def checkout(url, path, commit):
    if not (path / '.git').exists():
        run('git', 'clone', '--filter=blob:none', '--no-checkout', url, path)
    run('git', '-C', path, 'checkout', '--detach', commit)

parser = argparse.ArgumentParser()
parser.add_argument('--work-dir', type=Path, required=True)
parser.add_argument('--ndk', type=Path, required=True)
parser.add_argument('--cmake-dir', type=Path, required=True)
parser.add_argument('--output', type=Path, required=True)
args = parser.parse_args()
work = args.work_dir.resolve()
work.mkdir(parents=True, exist_ok=True)
llama, binding, source = work/'llama', work/'binding', work/'source'
checkout('https://github.com/ggml-org/llama.cpp.git', llama, LLAMA_COMMIT)
checkout('https://github.com/ljcamargo/kotlinllamacpp.git', binding, BRIDGE_COMMIT)
bridge = source/'bridge'
bridge.mkdir(parents=True, exist_ok=True)
upstream = binding/'llamaCpp/src/main/cpp'
for p in list((upstream/'lib').glob('rn-*')) + list((upstream/'lib').glob('anyascii.*')) + [upstream/'jni.cpp']:
    if p.is_file():
        shutil.copy2(p, bridge/p.name)
run('patch', '-p1', '-i', ROOT/'tools/llama_runtime/bridge.patch', cwd=bridge)
run('patch', '-p1', '-i', ROOT/'tools/llama_runtime/performance.patch', cwd=bridge)
run('patch', '-p1', '-i', ROOT/'tools/llama_runtime/embedding.patch', cwd=bridge)
shutil.copy2(ROOT/'tools/llama_runtime/CMakeLists.txt', source/'CMakeLists.txt')
cmake = args.cmake_dir/'cmake'
libraries = {}
variants = {
    'arm64-v8a': [('rnllama', 'armv8-a'), ('rnllama_v8', 'armv8-a'),
                  ('rnllama_v8_2', 'armv8.2-a'), ('rnllama_v8_2_dotprod', 'armv8.2-a+dotprod'),
                  ('rnllama_v8_2_i8mm', 'armv8.2-a+i8mm'),
                  ('rnllama_v8_2_dotprod_i8mm', 'armv8.2-a+dotprod+i8mm')],
    'x86_64': [('rnllama', ''), ('rnllama_x86_64', '')],
}
for abi, targets in variants.items():
    build = work/('build-'+abi)
    previous_arch = None
    for name, arch in targets:
        if arch != previous_arch:
            run(cmake, '-S', source, '-B', build, '-G', 'Ninja',
                '-DCMAKE_MAKE_PROGRAM='+str(args.cmake_dir/'ninja'),
                '-DCMAKE_TOOLCHAIN_FILE='+str(args.ndk/'build/cmake/android.toolchain.cmake'),
                '-DANDROID_ABI='+abi, '-DANDROID_PLATFORM=android-24', '-DCMAKE_BUILD_TYPE=Release',
                '-DLLAMA_SOURCE_DIR='+str(llama), '-DGGML_CPU_ARM_ARCH='+arch)
            run(cmake, '--build', build, '--target', 'rnllama', '-j', '8')
        packed = work/('lib-'+abi+'-'+name+'.so')
        shutil.copy2(build/'librnllama.so', packed)
        run(args.ndk/'toolchains/llvm/prebuilt/darwin-x86_64/bin/llvm-strip', '--strip-unneeded', packed)
        libraries[f'jni/{abi}/lib{name}.so'] = packed.read_bytes()
        previous_arch = arch
base = ROOT/'modules/ai-engine/libs/llamacpp-fixed.aar'
if args.output.resolve() == base.resolve():
    raise ValueError('Use a separate output path, then validate and copy the AAR.')
provenance = {
    'llama_commit': subprocess.check_output(['git', '-C', str(llama), 'rev-parse', 'HEAD'], text=True).strip(),
    'bridge_commit': BRIDGE_COMMIT,
    'ndk': args.ndk.name,
    'embedding_patch_sha256': hashlib.sha256((ROOT/'tools/llama_runtime/embedding.patch').read_bytes()).hexdigest(),
    'performance_patch_sha256': hashlib.sha256((ROOT/'tools/llama_runtime/performance.patch').read_bytes()).hexdigest(),
    'bridge_patch_sha256': hashlib.sha256((ROOT/'tools/llama_runtime/bridge.patch').read_bytes()).hexdigest(),
    'libraries': {k: hashlib.sha256(v).hexdigest() for k, v in libraries.items()},
}
args.output.parent.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(base) as original, zipfile.ZipFile(args.output, 'w', zipfile.ZIP_DEFLATED) as out:
    for item in original.infolist():
        if item.filename not in libraries and item.filename != 'assets/chatagent-runtime.json':
            out.writestr(item, original.read(item.filename))
    for name, data in libraries.items():
        out.writestr(name, data)
    out.writestr('assets/chatagent-runtime.json', json.dumps(provenance, indent=2))
print(json.dumps(provenance, indent=2))
