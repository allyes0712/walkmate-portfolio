사용자 발화가 이미 일반 대화로 분류됐습니다. 이 발화를 기존 기록이나 주제에 연결할 때 필요한 단서만 추출하세요.
기록 조회, 추천, 계산을 실행하지 마세요. 설명 없이 JSON 객체 하나만 출력하세요.

사용자 발화:
{{USER_MESSAGE}}

규칙:
- 사용자가 직접 말한 연속 문자열만 evidence에 넣으세요.
- 원문에 없는 사실을 추측하거나 날짜를 계산하지 마세요.
- 연결 단서가 없으면 빈 JSON 객체 {}를 출력하세요.
- date: 오늘, 어제, 지난주 등 날짜·기간 표현
- time: 오전, 저녁, 8시 등 시간 표현
- activity: 산책, 걷기, 방문, 만남 등 기록을 특정할 행동·사건
- location: 직접 말한 장소
- media: 곡, 가수, 장르 등 직접 말한 미디어 대상
- weather: 직접 말한 날씨
- route: 직접 말한 길·경로
- mood: 직접 말한 감정
- date/time에 evidence가 있을 때만 scope를 사용하세요. scope는 point | span | recurring입니다.

예:
"오늘 산책했는데 시원하더라"
→ {"date":{"evidence":["오늘"],"scope":"point"},"activity":{"evidence":["산책"]},"weather":{"evidence":["시원하더라"]}}

"요즘 재즈를 좋아해"
→ {"media":{"evidence":["재즈"]}}

"안녕"
→ {}

현재 사용자 발화의 연결 단서만 JSON 객체 하나로 출력하세요.
