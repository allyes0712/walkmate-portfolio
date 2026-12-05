#!/usr/bin/env python3
"""Loopback-only static host + Ollama/llama.cpp relay. No third-party packages."""
import argparse
import errno
import json
import sys
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

ROOT = Path(__file__).resolve().parent

class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT), **kwargs)

    def allowed(self):
        origin = self.headers.get('Origin')
        port = self.server.server_port
        origins = (None, 'null', f'http://127.0.0.1:{port}', f'http://localhost:{port}',
                   'http://127.0.0.1:63342', 'http://localhost:63342')
        return origin in origins and self.headers.get('Host') in (f'127.0.0.1:{port}', f'localhost:{port}')

    def end_headers(self):
        if self.allowed():
            self.send_header('Access-Control-Allow-Origin', self.headers.get('Origin', f'http://127.0.0.1:{self.server.server_port}'))
            self.send_header('Vary', 'Origin')
            self.send_header('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
            self.send_header('Access-Control-Allow-Headers', 'Content-Type')
        self.send_header('Cache-Control', 'no-store')
        super().end_headers()

    def reply(self, code, payload):
        body = json.dumps(payload, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self):
        self.reply(200 if self.allowed() else 403, {})

    def do_GET(self):
        if not self.allowed():
            return self.reply(403, {'error': '로컬 페이지에서만 접근할 수 있습니다.'})
        if self.path == '/':
            self.path = '/memory-graph.html'
        if self.path == '/health':
            return self.reply(200, {'ok': True})
        return super().do_GET()

    def do_POST(self):
        if not self.allowed():
            return self.reply(403, {'error': '허용되지 않은 Origin 또는 Host입니다.'})
        if self.path not in ('/llm/chat', '/llm/models'):
            return self.reply(404, {'error': '알 수 없는 경로입니다.'})
        try:
            size = int(self.headers.get('Content-Length', '0'))
            if not 0 < size <= 2_000_000:
                raise ValueError('요청은 2MB 이하여야 합니다.')
            data = json.loads(self.rfile.read(size))
            backend = data.get('backend', 'ollama')
            port = int(data.get('port', 11434 if backend == 'ollama' else 8080))
            if backend not in ('ollama', 'llamacpp') or not 1024 <= port <= 65535:
                raise ValueError('백엔드 또는 포트가 올바르지 않습니다.')
            base = f'http://127.0.0.1:{port}'
            if self.path == '/llm/models':
                endpoint = '/api/tags' if backend == 'ollama' else '/v1/models'
                request = Request(base + endpoint)
            else:
                model, messages = data.get('model'), data.get('messages')
                if not isinstance(model, str) or not model.strip() or not isinstance(messages, list):
                    raise ValueError('model과 messages가 필요합니다.')
                schema = data.get('schema', {})
                if backend == 'ollama':
                    endpoint = '/api/chat'
                    payload = dict(model=model, messages=messages, stream=False, think=False, format=schema, options={'temperature': 0, 'num_ctx': 16384, 'num_predict': 2200})
                else:
                    endpoint = '/v1/chat/completions'
                    payload = dict(model=model, messages=messages, stream=False, temperature=0, max_tokens=2200, response_format={'type':'json_object','schema':schema})
                request = Request(base + endpoint, json.dumps(payload).encode(), {'Content-Type': 'application/json'})
            with urlopen(request, timeout=180) as response:
                result = json.load(response)
            if self.path == '/llm/models':
                names = [m.get('name') for m in result.get('models', [])] if backend == 'ollama' else [m.get('id') for m in result.get('data', [])]
                return self.reply(200, {'models': names})
            text = result.get('message', {}).get('content') if backend == 'ollama' else result.get('choices', [{}])[0].get('message', {}).get('content')
            self.reply(200, {'content': text, 'model': result.get('model', model)})
        except HTTPError as error:
            self.reply(502, {'error': f'로컬 LLM HTTP {error.code}. 모델 이름과 서버 상태를 확인하세요.'})
        except (URLError, TimeoutError) as error:
            self.reply(502, {'error': '로컬 LLM에 연결하지 못했습니다. 서버 실행 여부와 포트를 확인하세요.'})
        except (ValueError, TypeError, KeyError) as error:
            self.reply(400, {'error': str(error)})

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--port', type=int, default=8876)
    args = parser.parse_args()
    try:
        server = ThreadingHTTPServer(('127.0.0.1', args.port), Handler)
    except OSError as error:
        if error.errno != errno.EADDRINUSE:
            raise
        try:
            with urlopen(f'http://127.0.0.1:{args.port}/health', timeout=2) as response:
                healthy = json.load(response).get('ok') is True
            with urlopen(f'http://127.0.0.1:{args.port}/', timeout=2) as response:
                same_app = b'Memory Atlas' in response.read(4096)
        except (OSError, ValueError, HTTPError, URLError):
            healthy = same_app = False
        if healthy and same_app:
            print(f'Memory Atlas가 이미 실행 중입니다: http://127.0.0.1:{args.port}/')
            sys.exit(0)
        print(f'{args.port} 포트를 다른 프로그램이 사용 중입니다. --port 8877처럼 다른 포트로 실행하세요.', file=sys.stderr)
        sys.exit(2)
    print(f'Memory Atlas: http://127.0.0.1:{args.port}', flush=True)
    server.serve_forever()
