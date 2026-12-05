package com.example.chatagent.capability.ai.prompt

internal fun sanitizeLlmText(raw: String): String {
        return raw.replace("<turn|>", "").replace("<|turn>model", "").replace("<|end|>", "")
            .replace("<|im_end|>", "")
            .replace("<|endoftext|>", "")
            .replace("<|im_start|>", "")
            .replace("<|eot_id|>", "")
            .replace("<|begin_of_text|>", "")
            .replace("<|start_header_id|>", "")
            .replace("<|end_header_id|>", "")
            .replace("<end_of_turn>", "")
            .replace("<start_of_turn>model", "")
            .replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "")
            .trimStart()
    }

