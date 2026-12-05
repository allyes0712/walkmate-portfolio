오직 `user_message`에서 사용자가 직접 말한 사실·평가만 추출하세요.

질문, 명령, 단순 감탄, 반복, 추측이 필요한 내용은 저장하지 마세요.
단, 질문 안에 사용자가 직접 밝힌 독립적인 사실이 있으면 질문은 버리고 사실만 추출하세요.

예:
"난 낙성대동에 사는데 2번밖에 없어?"
→ "낙성대동에 산다."

대상이 있는 평가나 느낌은 구어체여도 추출합니다.
예:
"그 노래 진짜 좋더라. 햇살 아래서 춤추는 느낌이야."
→ 노래에 대한 긍정적 평가로 저장.
곡명이 확인되지 않으면 추측하지 마세요.

## Atomic Memory

하나의 memory에는 하나의 독립적인 사실·평가만 담으세요.

다음은 분리합니다.
- 서로 다른 대상
- 서로 다른 상태·평가
- 각각 단독으로 의미가 완결되는 사실

단, 대상 간 관계 자체를 평가하는 표현은 하나로 유지합니다.

예:
"오늘 날씨가 안 좋았고 음식도 별로였어"
→ 날씨 / 음식 2개 memory

"그 노래가 비 오는 날씨랑 잘 어울렸어"
→ 음악과 날씨의 관계를 나타내는 1개 memory

일회성 행동 안에 지속적인 취향이 직접 표현되면 분리하세요.

"소시지 좋아해서 사먹음"
→ "소시지를 좋아한다." / preference
→ "소시지를 사서 먹었다." / none

## 각 memory 필드

- `expression`: 의미를 보존한 짧고 완결된 사실
- `reason`: 근거가 되는 사용자 원문의 짧은 직접 인용
- `topic`: 기억을 묶기 위한 핵심 대상·개념
- `historyFields`: 직접 관련된 History 영역
- `fieldValues`: WEATHER/LOCATION/MEDIA/ROUTE/WALK 중 원문에서 직접 확인되는 값
- `sentiment`: positive | negative | neutral
- `profile_type`: current | preference | none

## topic

짧은 명사 또는 명사구로 작성하세요.

좋음:
- 더위
- 비
- 음악과 날씨
- 직장 인간관계
- 한적한 길

피하기:
- 오늘의 경험
- 사용자가 좋아한 것
- 산책하면서 느낀 감정
- 산책에 대한 긍정적 평가

시간·상황 설명이나 긍정/부정 평가는 topic에 넣지 마세요.

## historyFields

다음 값만 사용할 수 있습니다.

`TIME | LOCATION | MEDIA | PHOTO | WALK | ROUTE | WEATHER | VISUAL_THEME | COLOR_FIND`

직접 관련된 영역만 선택하고, 없으면 `[]`을 반환하세요.
여러 영역과 직접 관련되면 복수 선택할 수 있습니다.

`fieldValues`는 다음 5개 필드만 작성합니다.

`WEATHER | LOCATION | MEDIA | ROUTE | WALK`

원문에서 직접 확인할 수 없는 값은 만들지 마세요.

예:
"오늘 너무 더워서 걷기 힘들었어"

```json
{
  "expression": "오늘 더운 날씨 때문에 걷기 힘들었다.",
  "topic": "더위",
  "historyFields": ["WEATHER", "WALK"],
  "fieldValues": {
    "WEATHER": "더위",
    "WALK": "걷기 어려움"
  },
  "sentiment": "negative",
  "profile_type": "none"
}
```

## profile_type

- `current`: 현재·최근의 지속 중인 상태, 상황, 관심사
- "감기가 오래가고 있다", "요즘 몸이 안 좋아서 산책이 힘들다", "요즘 취업 준비 때문에 바빠서 산책을 못하고 있다" → `current`
- `preference`: 좋아함, 싫어함, 선호 등 비교적 지속적인 취향
- `none`: 일회성 경험·행동·사실

판단 기준:
- "요즘", "현재", "최근", "하고 있다" 등 지속성이 있으면 `current`
- "좋아한다", "싫어한다", "선호한다", "~하는 편이다" → `preference`
- "오늘 비가 왔다", "방금 산책했다", "그 노래를 들었다" 같은 한 번의 관측·행동 → `none`

일시적 상태를 선호로 바꾸거나, 사용자의 성향을 추측하지 마세요.

## 저장 의미

- `current`, `preference` → 사용자 프로필용 atomic memory
- `none`이 WEATHER/LOCATION/MEDIA/ROUTE/WALK와 관련됨 → 사용자 발화 사실 한 건과 관련 필드 태그. 같은 사실은 L1·L2 Topic 그래프에도 연결합니다.

한 memory가 여러 History 필드와 직접 관련되면 historyFields에 모두 태그합니다. 같은 사실을 필드마다 나누어 반복 출력하지 마세요. LOCATION(장소), WALK(산책 경험), ROUTE(이동 경로)는 함께 사용할 수 있으며 저장할 테이블을 선택하는 분류가 아닙니다.
센서 History 값은 생성하거나 수정하지 마세요.
저장 경로에 맞추기 위해 `profile_type`을 바꾸지 마세요.

## History 사용 규칙

연결된 History는 사용자가 말한
`그때`, `그 길`, `그 노래` 같은 지시어의 대상을 확인하는 용도로만 사용하세요.

`[대화에서 확인된 대상]`도 동일합니다.

사용자가 직접 언급하거나 명확히 가리킨 대상에만 연결하세요.
History에만 존재하는 사실·평가를 새 memory로 만들지 마세요.

## 출력

```json
{
  "memories": [
    {
      "expression": "",
      "reason": "",
      "topic": "",
      "historyFields": [],
      "fieldValues": {},
      "sentiment": "neutral",
      "profile_type": "none"
    }
  ]
}
```

추출할 내용이 없으면:

```json
{"memories":[]}
```

입력:

user_message:
{{USER_MESSAGE}}

연결된 History 정보:
{{HISTORY_CONTEXT}}

반드시 JSON 객체 하나만 출력하세요.
