# Memory Atlas

합성 발화에서 개별 기억을 추출하고 주제에 연결하는 독립형 HTML입니다.

## 실행

프로젝트 루트에서 다음을 실행합니다.

```bash
python3 -X utf8 visualizations/memory-graph/build.py
python3 visualizations/memory-graph/serve.py
```

브라우저에서 `http://127.0.0.1:8876/`을 엽니다. Ollama가 `127.0.0.1:11434`에서 실행되고 `gemma4:e2b`가 설치되어 있으면 발화만 입력한 뒤 **Atomic memory 추출 → 주제 분류**를 누릅니다. 두 단계 모두 기본 모델 `gemma4:e2b`를 사용하며, 설치 모델을 확인할 때 다른 모델로 자동 변경하지 않습니다. 첫 단계는 앱의 `memory_extraction.md` 원본 프롬프트를 빌드할 때 그대로 포함해 `expression`, `reason`, `topic`, `historyFields`, `sentiment`, `profile_type`을 추출합니다. 두 번째 단계는 [`prompt.md`](prompt.md)로 각 atomic memory의 L1·L2만 분류합니다. 저장 전에 각 표현·주제·Profile 유형을 수정하거나 기억을 제외할 수 있습니다. llama.cpp 서버를 쓰려면 백엔드와 포트, 모델 이름을 화면에서 바꿉니다. 로컬 연결 서버는 기본적으로 `127.0.0.1`에서만 요청을 받고, 모델 호출도 루프백 주소로만 보냅니다.

`Address already in use`가 나오면 이전에 실행한 Memory Atlas 서버가 남아 있을 수 있습니다. 이제 같은 명령을 다시 실행하면 기존 서버 주소를 안내합니다. 다른 프로그램이 8876 포트를 사용한다면 `python3 visualizations/memory-graph/serve.py --port 8877`로 실행하고 `http://127.0.0.1:8877/`을 여세요.

`memory-graph.html`은 그래프와 코드가 포함된 단일 파일입니다. 서버가 실행 중이면 파일을 직접 열어도 로컬 LLM 연결을 사용할 수 있습니다. 서버 없이도 그래프 탐색과 직접 Topic 지정은 가능합니다.

Android Studio 미리보기(`http://localhost:63342/...`)에서 열어도 **로컬 연결 서버**는 `http://127.0.0.1:8876`으로 유지됩니다. IDE 미리보기는 정적 파일만 제공하므로, 분류를 사용하려면 별도로 `serve.py`가 실행 중이어야 합니다.

`Unexpected token '<'` 오류는 HTML을 JSON으로 읽을 때 발생합니다. LLM 연결 중이면 화면의 **로컬 연결 서버**가 `http://127.0.0.1:8876`처럼 `serve.py`의 주소인지 확인하세요. **JSON 불러오기**에서는 `.html`이 아니라 **JSON 내보내기**로 저장한 `.json` 파일을 선택하세요. 이제 두 경우 모두 화면에 구체적인 안내가 표시됩니다.

## 데이터와 동작

- L1은 History field 영역과 의미 영역으로 나뉩니다. `WALK`는 `ACTIVITY`에 대응하고, `FOOD`도 미리 정의된 의미 영역입니다.
- L2는 표준 Topic이며 별칭과 병합 이력을 보존합니다. L3는 원본 expression, reason, 원본 topic, historyId, sourceMessageId를 보존합니다. 한 기억은 여러 L2에 연결할 수 있습니다.
- 앱의 atomic 추출 단계가 발화에서 독립적인 memory를 0개 이상 분리하고 `current`·`preference`·`none` 중 하나의 `profile_type`을 붙입니다. 각 결과는 원문 근거·원본 Topic·History field·평가를 보존합니다. 이어서 로컬 모델이 각 memory의 L1·L2를 분류합니다. 예를 들어 더위와 산책이 각각 독립된 정보로 추출되면 기억 2개를 `WEATHER → 더위`, `ACTIVITY → 산책`에 연결합니다. 출력 L1이 기존 History field 또는 의미 영역과 같으면 그 노드를 재사용하고, 없으면 새 의미 영역을 만듭니다. L2도 같은 L1 아래 동일한 이름·별칭의 Topic이 있으면 재사용합니다. 직접 등록은 고급 입력에서 한 기억을 여러 Topic에 연결할 수 있습니다.
- `profile_type`은 상단 유형별 개수, 기억 노드, 하단 목록, 기억 상세에 표시됩니다. 새로 추출한 기억은 모델이 반환한 값을 사용합니다.
- HTML은 발화만 입력받으므로 앱의 연결된 History 정보는 전달하지 않고 `연결된 History 없음`을 사용합니다. `그때`, `그 길` 같은 지시 대상의 실제 History 조회는 이 독립형 HTML에서 하지 않습니다.
- 모델이 `FEELING` L1을 반환하면 재분류를 요청합니다. 이전에 브라우저에 저장된 `FEELING` 영역은 열 때 제거합니다. 다른 Topic 연결이 없는 기억은 원문을 보존하고 `OTHER → 분류 대기`로 옮깁니다.
- **L1 관리 → Gemma로 병합 후보 찾기**는 병합 제안만 표시합니다. 각 병합은 사용자가 선택할 때 적용됩니다. 직접 병합은 Topic 상세에서 할 수 있습니다.
- 변경 사항은 브라우저 `localStorage`에 저장됩니다. **JSON 내보내기**로 백업하고, **현재 HTML 저장**으로 현재 그래프가 포함된 새 단일 파일을 내려받을 수 있습니다. JSON 불러오기는 전체 그래프 복원 또는 atomic memory 배열 추가를 지원합니다.
- 앱에는 별도의 Room Topic 연결과 Status 그래프가 있지만, 이 HTML은 앱 DB와 자동 동기화하지 않습니다. 이 HTML의 새 `profile_type`은 브라우저 그래프 JSON에 저장됩니다.

## 재생성 및 검사

`atomic-claims.snapshot.json`은 공개용 합성 발화입니다. 초기 분류를 새로 만들려면 위 로컬 서버가 실행 중인 상태에서 `node visualizations/memory-graph/generate-seed.cjs`를 실행하고, 이어서 `python3 visualizations/memory-graph/build.py`를 실행합니다. 초기 그래프와 제안 이력은 `seed.json`에 있습니다.

```bash
node --test visualizations/memory-graph/graph.test.cjs
```
