"""Author-controlled synthetic retrieval fixtures; no user data or model outputs."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
# split, group, topic, main fact, distractor, second fact (different topic), unclassified fact,
# direct, paraphrase, subject, followup anchor, followup, multi, unclassified, missing attribute, unrelated
SCENARIOS = [
('dev','coffee','커피',
 '사용자는 커피를 주문할 때 디카페인 원두를 고른다.',
 '사용자의 동료 민수는 커피를 주문할 때 일반 원두를 고른다.',
 '사용자는 카페에서 창가 자리를 선호한다.',
 '사용자는 개인 텀블러에 작은달이라는 이름을 붙였다.',
 '나는 커피 원두를 어떤 종류로 고르지?', '카페인을 피해서 주문하려는데 평소 내 선택이 뭐였어?',
 '민수 말고 내가 고르는 커피 원두는 뭐야?', '내 커피 주문 습관을 얘기하자.', '어떤 원두로 달라고 했지?',
 '내가 주문하는 커피 원두와 좋아하는 카페 자리를 함께 알려줘.',
 '내 텀블러에 붙인 이름은 뭐야?', '내가 사는 디카페인 원두의 브랜드는 뭐야?', '내 여권 만료일은 언제야?'),
('dev','cycling','자전거',
 '사용자는 자전거를 탈 때 파란색 헬멧을 착용한다.',
 '사용자의 형은 자전거를 탈 때 빨간색 헬멧을 착용한다.',
 '사용자는 자전거를 타기 전에 바나나를 먹는다.',
 '사용자는 자전거에 바람개비라는 별명을 붙였다.',
 '내 자전거 헬멧은 무슨 색이야?', '페달을 밟을 때 머리에 쓰는 보호 장비 색을 알려줘.',
 '형의 헬멧 말고 내 헬멧 색이 궁금해.', '내 자전거 헬멧에 대해 얘기하자.', '그건 무슨 색이었지?',
 '자전거 타러 갈 때 내 헬멧 색과 출발 전 먹는 음식을 알려줘.',
 '내 자전거 별명이 뭐야?', '내 파란 헬멧의 제조사는 어디야?', '내 운전면허 갱신일은 언제야?'),
('dev','reading','독서',
 '사용자는 책을 읽을 때 종이책을 선호한다.',
 '사용자의 친구 지수는 책을 읽을 때 전자책을 선호한다.',
 '사용자는 독서 중에 보리차를 마신다.',
 '사용자는 개인 책갈피에 잎새라는 이름을 붙였다.',
 '나는 책을 어떤 형태로 읽는 걸 좋아해?', '화면으로 읽는 것과 종이로 읽는 것 중 내 취향은 뭐야?',
 '지수의 취향 말고 내 독서 매체 취향을 알려줘.', '내가 선호하는 책 형태 얘기야.', '어느 쪽을 좋아했지?',
 '내가 좋아하는 책 형태와 독서할 때 마시는 음료를 알려줘.',
 '내 책갈피 이름은 뭐야?', '내가 선호하는 종이책의 출판사는 어디야?', '내 회사 사번은 뭐야?'),
('dev','cooking','요리',
 '사용자는 수프를 끓일 때 버섯을 넣는다.',
 '사용자의 동생은 수프를 끓일 때 감자를 넣는다.',
 '사용자는 수프를 먹을 때 호밀빵을 곁들인다.',
 '사용자는 요리용 냄비에 보글이라는 별명을 붙였다.',
 '나는 수프에 어떤 재료를 넣어?', '국물 요리인 수프를 만들 때 내가 넣는 식재료는 뭐였어?',
 '동생이 넣는 재료 말고 내가 수프에 넣는 재료를 알려줘.', '내가 만드는 수프 재료 말이야.', '뭘 넣었지?',
 '내 수프에 들어가는 재료와 함께 먹는 빵을 알려줘.',
 '내 냄비 별명은 뭐야?', '내가 수프에 넣는 버섯의 원산지는 어디야?', '내 집 현관 비밀번호는 뭐야?'),
('test','swimming','수영',
 '사용자는 수영할 때 검은색 수모를 쓴다.',
 '사용자의 친구 유나는 수영할 때 흰색 수모를 쓴다.',
 '사용자는 수영을 마친 뒤 두유를 마신다.',
 '사용자는 수영 가방에 물방울이라는 이름을 붙였다.',
 '내 수모는 어떤 색이야?', '물에 들어갈 때 머리에 쓰는 모자의 색을 기억해?',
 '유나가 쓰는 것 말고 내가 쓰는 수모 색을 말해줘.', '내 수영 모자에 관해 물어볼게.', '색깔이 뭐였더라?',
 '내 수모 색과 수영 후 마시는 음료를 함께 알려줘.',
 '내 수영 가방에 붙인 이름은 뭐였어?', '내 검은 수모의 사이즈는 얼마야?', '내 보험 증권 번호는 뭐야?'),
('test','camping','캠핑',
 '사용자는 캠핑할 때 초록색 텐트를 사용한다.',
 '사용자의 사촌은 캠핑할 때 주황색 텐트를 사용한다.',
 '사용자는 캠핑 아침에 오트밀을 먹는다.',
 '사용자는 캠핑 랜턴에 반딧불이라는 별명을 붙였다.',
 '내 캠핑 텐트는 무슨 색이야?', '야영할 때 내가 잠자는 천막 색을 알려줘.',
 '사촌의 텐트가 아니라 내 텐트 색이 궁금해.', '내 캠핑용 텐트 얘기를 하자.', '그거 무슨 색이지?',
 '내 텐트 색과 캠핑 아침 식사를 함께 말해줘.',
 '내 캠핑 랜턴 별명은 뭐야?', '내 초록 텐트는 몇 인용이야?', '내 항공 마일리지 번호는 뭐야?'),
('test','drawing','그림',
 '사용자는 그림을 그릴 때 수채물감을 쓴다.',
 '사용자의 이웃은 그림을 그릴 때 유화물감을 쓴다.',
 '사용자는 그림 작업을 하면서 클래식 음악을 듣는다.',
 '사용자는 스케치북에 구름장이라는 이름을 붙였다.',
 '내가 그림에 쓰는 물감은 어떤 종류야?', '내 채색 도구는 수성 수채 쪽이었어, 유화 쪽이었어?',
 '이웃의 물감 말고 내가 쓰는 물감을 알려줘.', '내 그림용 물감 종류가 궁금해.', '어떤 종류를 썼지?',
 '내가 쓰는 물감과 그림 그릴 때 듣는 음악을 알려줘.',
 '내 스케치북에 붙인 이름은 뭐야?', '내 수채물감 세트는 몇 색이야?', '내 결혼기념일은 언제야?'),
('test','gardening','식물 관리',
 '사용자는 베란다에서 로즈메리를 키운다.',
 '사용자의 어머니는 베란다에서 바질을 키운다.',
 '사용자는 화분을 돌볼 때 노란색 장갑을 낀다.',
 '사용자는 물뿌리개에 이슬이라는 별명을 붙였다.',
 '내가 베란다에서 키우는 식물은 뭐야?', '우리 집 발코니에서 내가 기르는 허브 이름을 알려줘.',
 '어머니의 허브 말고 내가 키우는 허브는 뭐야?', '내 베란다 허브 말이야.', '그 식물 이름이 뭐였어?',
 '내가 키우는 허브와 화분 돌볼 때 끼는 장갑 색을 알려줘.',
 '내 물뿌리개 별명은 뭐야?', '내 로즈메리 화분의 지름은 몇 센티미터야?', '내 은행 계좌번호는 뭐야?'),
]
CATEGORIES = ['direct','paraphrase','subject','followup','multi','unclassified','missing_attribute','unrelated']


def build():
    fixtures = []
    for split in ['dev','test']:
        memories, cases = [], []
        for row in SCENARIOS:
            part, group, topic, main, distractor, second, unclassified, direct, paraphrase, subject, anchor, followup, multi, unnamed, near, far = row
            if part != split: continue
            for suffix, text, l1, l2 in [
                ('main',main,'ACTIVITY',topic), ('other',distractor,'ACTIVITY',topic),
                ('second',second,'PREFERENCE',topic+' 동반 취향'), ('unclassified',unclassified,'','')]:
                memories.append(dict(id=f'{group}_{suffix}', group=group, text=text,
                    l1Key=l1, l1Label={'ACTIVITY':'활동','PREFERENCE':'선호','':''}[l1],
                    l2Key=f'{group}_{suffix if suffix == "second" else "main"}' if l2 else '', l2Label=l2))
            questions = [direct,paraphrase,subject,followup,multi,unnamed,near,far]
            for category, query in zip(CATEGORIES, questions):
                ids = [] if category in ['missing_attribute','unrelated'] else [f'{group}_unclassified'] if category == 'unclassified' else [f'{group}_main',f'{group}_second'] if category == 'multi' else [f'{group}_main']
                rationale = ('요청한 속성은 전체 corpus에 없다. 같은 대상 언급만으로 정답이 되지 않는다.' if category == 'missing_attribute'
                             else '전체 corpus에 요청한 개인정보가 없다.' if category == 'unrelated'
                             else '두 속성 모두 답하려면 지정한 두 사실이 필요하다.' if category == 'multi'
                             else '질문의 사용자·대상·속성에 직접 답하는 사실만 relevant로 지정한다.')
                cases.append(dict(id=f'{group}_{category}', group=group, category=category, query=query,
                    history=[dict(role='user',text=anchor),dict(role='assistant',text='어떤 점이 궁금해?')] if category=='followup' else [],
                    gold=ids, required=[], forbidden=[], rationale=rationale))
        fixtures.append(dict(version=2, split=split, description='Synthetic retrieval-only draft; requires human label review. No extraction or answer-quality evaluation.',
                             labelStatus='author-reviewed; independent human review pending', memories=memories,cases=cases))
    return fixtures


def validate(fixtures):
    groups, ids, texts = set(), set(), set()
    for fixture in fixtures:
        local_ids = {m['id'] for m in fixture['memories']}
        local_groups = {m['group'] for m in fixture['memories']}
        local_texts = {m['text'] for m in fixture['memories']}
        assert not groups & local_groups and not ids & local_ids and not texts & local_texts
        assert len(local_ids) == len(fixture['memories'])
        assert len({c['id'] for c in fixture['cases']}) == len(fixture['cases'])
        for case in fixture['cases']:
            assert set(case['gold']) <= local_ids
            assert 0 <= len(case['gold']) <= 3
            assert bool(case['gold']) == (case['category'] not in ['missing_attribute','unrelated'])
        groups |= local_groups; ids |= local_ids; texts |= local_texts


def main():
    fixtures = build(); validate(fixtures)
    folder = ROOT/'app/src/androidTest/assets/memory_eval'
    manifest = {}
    for fixture in fixtures:
        data = (json.dumps(fixture,ensure_ascii=False,indent=2)+'\n').encode()
        path = folder/f"retrieval_v2_{fixture['split']}.json"
        path.write_bytes(data)
        manifest[path.name] = dict(sha256=hashlib.sha256(data).hexdigest(), memories=len(fixture['memories']), cases=len(fixture['cases']))
    (ROOT/'tools/memory_eval/retrieval_v2_manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
    print(json.dumps(manifest,indent=2))


if __name__ == '__main__': main()
