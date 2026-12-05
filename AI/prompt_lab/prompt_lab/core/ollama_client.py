from __future__ import annotations

import json
import urllib.request
from typing import Any


def http_json(url: str, payload: dict[str, Any] | None, timeout: float) -> dict[str, Any]:
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=timeout) as response:
        value = json.load(response)
    if not isinstance(value, dict):
        raise ValueError("Ollama returned a non-object JSON response")
    return value


class OllamaClient:
    def __init__(self, base_url: str, timeout_seconds: float = 300) -> None:
        self.base_url = base_url.rstrip("/")
        self.timeout_seconds = timeout_seconds

    def tags(self) -> dict[str, Any]:
        return http_json(self.base_url + "/api/tags", None, 5)

    def chat(self, model: str, messages: list[dict[str, str]], options: dict[str, Any] | None = None, response_format: Any = "json", think: bool | None = False) -> dict[str, Any]:
        body: dict[str, Any] = {
            "model": model,
            "messages": messages,
            "stream": False,
            "options": options or {},
        }
        if response_format is not None:
            body["format"] = response_format
        if think is not None:
            body["think"] = think
        return http_json(self.base_url + "/api/chat", body, self.timeout_seconds)

