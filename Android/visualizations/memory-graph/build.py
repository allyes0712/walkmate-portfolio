#!/usr/bin/env python3
"""Build one portable HTML with scripts + local LLM seed embedded."""
import json
from pathlib import Path
root = Path(__file__).resolve().parent
template = (root / 'template.html').read_text()
seed = json.loads((root / 'seed.json').read_text())
# Android의 메모리 기능과 동일한 프롬프트를 독립 HTML에 포함한다.
prompt_root = root.parents[1] / 'app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory'
seed['atomicPrompt'] = (prompt_root / 'memory_extraction.md').read_text()
seed['atomicSystemPrompt'] = (prompt_root / 'memory_system.md').read_text()
seed['topicPrompt'] = (root / 'prompt.md').read_text()
parts = {
    '__BOOTSTRAP__': json.dumps(seed, ensure_ascii=False).replace('<', '\\u003c'),
    '__CORE__': (root / 'graph-core.js').read_text(),
    '__ATOMIC__': (root / 'atomic-extraction.js').read_text(),
    '__LLM__': (root / 'llm.js').read_text(),
    '__APP__': (root / 'app.js').read_text(),
}
for name, value in parts.items():
    template = template.replace(name, value)
(root / 'memory-graph.html').write_text(template)
print(root / 'memory-graph.html')
