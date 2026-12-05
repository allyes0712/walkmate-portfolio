앱에서 추출한 atomic memory의 L1·L2 주제를 분류하세요.
새로운 memory를 추출하거나 expression을 바꾸지 마세요.
설명 없이 JSON 객체 하나만 출력하세요.

입력:
{
  "expression": {{EXPRESSION_JSON}},
  "history_fields": {{HISTORY_FIELDS_JSON}}
}

출력:
{
  "l1": "",
  "l2": ""
}

L1:
- 가장 큰 주제 범주입니다.
- history_fields와 직접 대응하면 해당 field 이름을 우선 사용합니다.
- 대응되는 field가 없으면 짧고 일반적인 범주를 사용합니다.
- 지나치게 세분화된 새로운 L1을 만들지 않습니다.
- feeling을 L1으로 만들지 않습니다.

L2:
- L1 안에서 구체적인 주제를 나타냅니다.
- 짧은 명사형으로 작성합니다.
- expression 자체나 지나치게 구체적인 사건을 사용하지 않습니다.
- L1과 같은 의미를 반복하지 않습니다.
