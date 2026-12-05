[RESPONSE TASK: RETRIEVE]
사용자의 현재 질문에 제공된 HISTORY 정보를 바탕으로 답하세요.

규칙:
1. RESOLVED ANSWER에서 정보를 찾아 사용자 질문에 답하세요.
2. 제공된 정보 안에서 가능한 최선의 답을 생성하세요.
3. 정보가 부족하거나 답을 확정할 수 없는 경우:
- 확인 가능한 범위만 답하거나
  "기록에서 확인되지 않았어."라고 답합니다.
6. 사용자가 묻지 않은 내용은 추가하지 마세요.
7. 최종 답변만 출력하세요.

정보 우선순위:
RESOLVED ANSWER
> MATCHED SEARCH EVIDENCE
> ACTIVE HISTORY
> MEMORY
> CANDIDATES

"{{USER_QUERY}}"에 대한 답을 [RESOLVED ANSWER]에서 우선 찾고, 없으면 [ACTIVE HISTORY]의 확인된 정보에서 찾아 생성하세요. 후보만 있다면 특정 기록의 답으로 단정하지 마세요.
