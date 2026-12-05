# AI engine module

`ai-engine` contains the Android inference and embedding interfaces, their llama.cpp
implementations, and GGUF file/path handling. The host app owns model-role preferences,
chat prompts, memory extraction, databases, and model-selection UI.

The patched native runtime is `libs/llamacpp-fixed.aar`. This repository resolves it through
the root build's `flatDir` repository. The module's AAR alone cannot embed another AAR.

For use from another project, build a small Maven repository containing both artifacts:

```bash
./gradlew :ai-engine:publishAllPublicationsToDistributionBundleRepository
```

Copy `build/maven-repository`, register that directory as a Maven repository in the host,
and depend on `com.example.chatagent:ai-engine:1.0.0`. Its runtime metadata resolves the
included `local.llamacpp:llamacpp-fixed:1.0` artifact automatically.

## Pinned native runtime

The bundled runtime uses llama.cpp commit
`c479922ac520a08969b4c1dc154d7bbb3c386d85`, matching the CPU runtime used to
verify the fine-tuned Gemma 4 E2B GGUF. This loader permits omitted K and K-norm
weights in shared-KV layers. The JNI bridge comes from kotlinllamacpp commit
`c292c068bdd258203dd41fc6d0f08578eddd59f3`; its Java/Kotlin ABI is retained from
the existing AAR.

`tools/llama_runtime/bridge.patch` adapts the bridge to the pinned core APIs,
uses scoped `/proc/self/fd` paths for Android model/image access, forwards core
errors to the `LlamaNative` Logcat tag, and applies the requested JSON grammar.
Static core symbols are hidden to avoid collisions with other native libraries.
The app uses full model loads; the bridge rejects `vocab_only=true`.

To rebuild all ARM64 CPU variants and x86_64 libraries, use the local Android
NDK and SDK CMake installation:

```bash
python3 tools/llama_runtime/build.py \
  --work-dir /tmp/chatagent-native-rebuild \
  --ndk "$ANDROID_SDK_ROOT/ndk/29.0.13846066" \
  --cmake-dir "$ANDROID_SDK_ROOT/cmake/4.1.2/bin" \
  --output /tmp/llamacpp-fixed.aar
```

The output AAR contains `assets/chatagent-runtime.json` with source commits and
library SHA-256 hashes. Review and validate the output before replacing
`modules/ai-engine/libs/llamacpp-fixed.aar`.

The opt-in device test `GemmaRuntimeCompatibilityTest` requires the trained
`gemma-4-E2B-it-korean-request-temporal-v3-epoch3-GGUF-Q4_K_M.gguf` and base
`google_gemma-4-E2B-it-Q4_K_M.gguf` in the app's external `models` directory.
Enable it with instrumentation argument `-e runtimeCompatibility true`.
It checks model switching, bounded JSON generation, and recovery after loading
an invalid GGUF. It does not change saved model-role preferences.

## Native request metrics

`tools/llama_runtime/performance.patch` extends the existing JNI completion map with
`native_metrics`. The packaged Kotlin ABI is unchanged. Perf receives llama.cpp
prompt evaluation, decode and sampler time/count pairs; input, cached and generated
token counts (generated token IDs are counted directly in JNI, including the first
token that the older bridge prediction counter omitted); compute graph reuse; prompt preparation, native TTFT and native wall
time; and model lifetime load time. Context/sampler counters reset for each request,
before prompt preparation so image prompt evaluations are retained.

Native compute times are not application wall durations. `decode_tokens` counts
core evaluation steps and can differ from emitted output tokens. The initial
single-token evaluation of a cached prompt follows llama.cpp's native accounting.
Zero prompt evaluation time is valid with a cached prompt; a throughput is then
unavailable. Model load time belongs to the model's lifetime, not every request.
Old or alternative runtimes report unavailable native metrics, never fake zeros.

The AAR provenance includes `performance_patch_sha256` alongside the bridge patch
hash and hashes for all eight native library variants.

JNI also reports termination flags (EOS, stop word, output limit, context full,
interruption and context shift). A small 115 KB random GGUF fixture validates
request counter resets, cached prompt processing, and engine callback propagation
without loading user models or modifying model preferences. It is not a speed or
quality benchmark. Regenerate it with NumPy/PyYAML and the pinned gguf-py source:

```bash
python3 tools/llama_runtime/make_metrics_fixture.py \
  --gguf-source /tmp/chatagent-llama-c479922 \
  --output modules/ai-engine/src/androidTest/assets/native-metrics-fixture.gguf
```
