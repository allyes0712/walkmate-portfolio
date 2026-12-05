사용자 발화에서 추천 대상과 조건을 추출하세요.
추천 결과나 조건의 해석·계산은 하지 말고 JSON 객체 하나만 출력하세요.

사용자 발화:
{{USER_MESSAGE}}

직전 추천 도메인(없으면 []):
{{PREVIOUS_DOMAINS}}

## domains
ROUTE | MEDIA | OUTFIT의 배열입니다.

현재 요청의 대상을 모두 출력하세요. 대상이 생략된 후속 요청에서만 직전 추천 도메인을 참고하세요.
대상을 특정할 수 없으면 []로 출력하세요. 이전 도메인으로 조건이나 감정을 추측하지 마세요.

## action
- NEW: 새 추천
- ALTERNATIVE: 기존 특성을 유지하며 다른 후보 요청
- CLOSER: 더 가까운 경로 요청
- SHORTER: 더 짧은 경로 요청
- REFINE: 그 외 조건 변경

가까움·짧음 요청은 REFINE보다 CLOSER·SHORTER를 우선합니다.
"비슷한 분위기의 다른 곡"은 ALTERNATIVE, "더 잔잔한 곡으로"는 REFINE입니다.
반응만 있고 추천·변경 요청이 없으면 1단계 conversation에서 종료하며 이 단계의 입력 대상이 아닙니다.

## sentiment / evidence
sentiment는 직전 추천에 대한 평가만 나타냅니다.
- POSITIVE: 긍정 평가
- NEGATIVE: 부정 평가. 긍정·부정이 함께 있으면 NEGATIVE
- NONE: 평가 없음 또는 중립 평가

최상위 evidence에는 평가를 나타내는 원문 구절을 넣으세요. sentiment=NONE이면 ""입니다.
조건 변경이나 다른 후보 요청 자체는 부정 평가가 아닙니다.
"좋긴 한데 다른 길도 보여줘"는 ALTERNATIVE, POSITIVE입니다.
사용자 자신의 기분은 sentiment가 아니라 mood입니다.

## 조건
모든 조건 필드의 형식은 {"evidence":["원문 구절"]}입니다.
- date: 추천이 필요한 날짜·기간
- time: 추천이 필요한 시각·시간대
- activity: 예정된 활동. 산책·걷기·운동 등
- location: 지정한 장소·지역
- media: 지정한 음악·가수·장르 또는 원하는 음악 특성
- weather: 날씨 조건
- route: 지정한 경로 또는 원하는 길의 특성
- mood: 추천에 반영할 사용자 기분
- conditions: 수량·비교·제외 등 별도 해석이 필요한 조건 또는 다른 필드로 분류하기 어려운 조건

규칙:
- 현재 발화의 연속 문자열만 사용하세요. 번역·정규화·추측·날짜 계산은 하지 마세요.
- date/time에도 evidence만 출력하세요. scope, measure, 수량·단위 해석 필드는 출력하지 마세요.
- "3km 이내", "30분 정도", "2km 짧게", "힙합 말고"는 구절 전체를 conditions에 보존하세요.
  비교·제외 표현을 일부만 떼어 다른 필드에 넣지 마세요.
- "더 가까운 곳", "더 짧은 코스"만 있으면 action으로 표현합니다. 수량 등 추가 조건이 있으면 conditions에도 보존하세요.
- "잔잔한 노래"는 media, "조용한 길"은 route, "우울해서"는 mood입니다.
  음악이나 길을 설명하는 감정 표현을 사용자 mood로 넣지 마세요.
- 특성 없는 일반 대상명 "노래", "길", "옷"과 "어디 갈까", "뭐 들을까", "뭐 입지"는 조건이 아닙니다.
- 의미가 유지되는 짧은 구절을 선택하되, "집 근처", "매주 주말"처럼 하나의 조건을 쪼개지 마세요.
  "매주 주말 아침"은 date="매주 주말", time="아침"으로 나눕니다.
- 같은 조건을 여러 필드에 중복하지 마세요. 같은 활동을 반복 언급하면 대표 구절 하나만 추출하세요.
- 직전 추천에 대한 평가를 새 추천 조건으로 옮기지 마세요. 새로 원하는 조건만 추출하세요.

## 예시

"오늘 저녁 우울해서 산책하면서 잔잔한 노래 듣고 싶은데 추천해줘"
→
{"domains":["MEDIA"],"action":"NEW","sentiment":"NONE","evidence":"","date":{"evidence":["오늘"]},"time":{"evidence":["저녁"]},"activity":{"evidence":["산책"]},"mood":{"evidence":["우울해서"]},"media":{"evidence":["잔잔한 노래"]}}

"집 근처에서 3km 이내로 30분 정도 걷기 좋은 길 추천해줘"
→
{"domains":["ROUTE"],"action":"NEW","sentiment":"NONE","evidence":"","location":{"evidence":["집 근처"]},"activity":{"evidence":["걷기"]},"conditions":{"evidence":["3km 이내로","30분 정도"]}}

"아까 곡은 좋았어. 힙합 말고 다른 장르로 추천해줘"
→
{"domains":["MEDIA"],"action":"REFINE","sentiment":"POSITIVE","evidence":"좋았어","conditions":{"evidence":["힙합 말고 다른 장르로"]}}

domains, action, sentiment, evidence는 항상 출력하세요.
값이 없는 조건 필드만 생략하세요.
