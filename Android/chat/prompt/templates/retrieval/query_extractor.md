사용자 발화에서 History 검색의 출력값, 검색 조건, 집계 정보를 추출하세요.
설명 없이 JSON 객체 하나만 출력하세요.

request:
{{REQUEST_JSON}}

text:
{{USER_MESSAGE}}

request.type: retrieve | exists | aggregate | summarize
request.type은 다시 출력하지 마세요.

## request

outputs는 답으로 요구한 값만 포함하며 검색 조건은 제외합니다.
exists이면 outputs를 생성하지 않습니다.

허용:
record | date | time | activity | location | media |
weather | route | mood | distance | duration

## 검색 조건

조건별 evidence는 text의 연속 문자열을 그대로 사용하세요.
없는 정보는 추측하지 않고, 답으로 찾을 값은 조건에서 제외합니다.

- date: 날짜·기간
- time: 시각·시간대
- activity: 행동·활동·사건·목적·경험
- location: 장소·지역
- media: 곡·가수·앨범·장르 등 음악
- weather: 날씨·기온·습도
- route: 경로·길의 특성
- mood: 감정·기분
- measure: 거리·활동 지속시간 조건

measure 형식:
{"evidence":"원문","type":"distance|duration"}

## 추출 규칙

- 산책·걷기는 activity이며 route가 아닙니다.
- duration은 time이 아닙니다.
- 하나의 evidence를 의미가 다른 필드에 중복하지 마세요.
- "~한 날"의 사건은 activity이며 "날"은 date가 아닙니다.
- "그때", "그날"만으로 date를 생성하지 않습니다.
- "최근", "가장 최근", "최신"은 date입니다.
- 횟수 조건이 붙은 exists는 횟수를 계산하지 않고,
  장소·횟수·행동을 결합한 조건 전체를 activity.evidence에 보존합니다.
  이때 같은 장소를 location에 중복 추출하지 않습니다.
  별도의 날짜·시간 조건은 분리합니다.

## date/time scope

- point: 오늘, 어제, 지난주, 이번 달, 최근
- span: 최근 일주일, 지난 4일간
- recurring: 매일, 주말마다

date/time 추출 시 해당 scope를 지정합니다.

## aggregation

request.type이 aggregate일 때만 request.aggregations를 생성합니다.

operator: count | sum | average | max | min | top_count
field: record | media | location | distance | duration

- 횟수 → count(record)
- 총 거리·시간 → sum(distance|duration)
- 평균 거리·시간 → average(distance|duration)
- 가장 먼·오래 → max(distance|duration)
- 가장 짧은·적은 → min(distance|duration)
- 가장 많이 들은 → top_count(media)
- 가장 자주 간 → top_count(location)

집계 기준(field)과 답으로 원하는 값(outputs)을 구분하세요.
예:
"가장 오래 산책한 기록은?"
→ {"request":{"outputs":["record"],"aggregations":[{"operator":"max","field":"duration"}]},"activity":{"evidence":["산책한"]}}

## 출력

- 조건 필드: {"evidence":["원문"]}
- date/time: {"evidence":["원문"],"scope":"point|span|recurring"}
- measure: [{"evidence":"원문","type":"distance|duration"}]
- request: {"outputs":["값"],"aggregations":[{"operator":"연산","field":"대상"}]}

값이 없는 필드는 생략하세요.
현재 text만 분석해 JSON 객체 하나만 출력하세요.