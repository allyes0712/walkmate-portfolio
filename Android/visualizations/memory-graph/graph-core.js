/* Browser/Node shared, deterministic graph projection. No network or model calls. */
(function (root) {
  'use strict';
  const domains = [
    ['WEATHER', '날씨', 'history', ['WEATHER']], ['LOCATION', '장소', 'history', ['LOCATION']],
    ['ROUTE', '경로', 'history', ['ROUTE']], ['MEDIA', '미디어', 'history', ['MEDIA']],
    ['ACTIVITY', '활동', 'history', ['WALK']], ['TIME', '시간', 'history', ['TIME']],
    ['PHOTO', '사진', 'history', ['PHOTO']], ['VISUAL_THEME', '시각 테마', 'history', ['VISUAL_THEME']],
    ['COLOR_FIND', '색상 탐색', 'history', ['COLOR_FIND']], ['MOOD', '감정', 'semantic', []],
    ['PHYSICAL', '신체', 'semantic', []], ['RELATIONSHIP', '관계', 'semantic', []],
    ['WORK', '업무', 'semantic', []], ['FOOD', '음식', 'semantic', []],
    ['OTHER', '미분류', 'semantic', []]
  ].map(([id, label, source, fields]) => ({id, label, source, fields}));
  const groups = domains.map(d => d.id);
  const fieldDomain = Object.fromEntries(domains.flatMap(d => d.fields.map(f => [f, d.id])));
  const catalog = [
    ['FOOD', '굴국밥', ['굴 국밥'], /굴\s*국밥/],
    ['FOOD', '콩나물오징어국밥', ['콩나물 오징어 국밥', '콩나물오징어 국밥'], /콩나물\s*오징어\s*국밥/],
    ['FOOD', '국밥', [], /국밥/],
    ['LOCATION', '국밥집', ['국밥 가게', '국밥 식당'], /국밥\s*(집|가게|식당)/],
    ['FOOD', '커피', [], /커피/], ['FOOD', '파스타', [], /파스타/],
    ['WEATHER', '더위', ['더운 날씨', '무더위'], /더위|무더위|더워|더운|덥/],
    ['WEATHER', '추위', ['추운 날씨'], /추위|추워|추운|춥/],
    ['WEATHER', '비', ['비 오는 날씨', '비 오는 날'], /비 오는|비가|빗속|빗길|장마/],
    ['ACTIVITY', '산책', ['걷기', '걷는 것'], /산책|걷기|걷는|걸었|걷고/],
    ['ACTIVITY', '달리기', ['러닝', '조깅'], /달리기|러닝|조깅/],
    ['ROUTE', '한적한 길', ['사람이 적은 길'], /한적한 길|사람이 (적|별로 없)/],
    ['ROUTE', '조용한 길', ['소음이 적은 길'], /조용한 길|소음이 적은 길/],
    ['MEDIA', '재즈', ['jazz'], /재즈|jazz/i],
    ['MEDIA', '클래식', ['classical'], /클래식|classical/i],
    ['MEDIA', '음악', ['음악 감상', '노래'], /음악|노래/],
    ['PHYSICAL', '피로', ['피곤함'], /피로|피곤|지쳤/],
    ['MOOD', '기분', [], /기분/],
    ['MEDIA', '영상', ['동영상'], /영상|동영상/],
    ['RELATIONSHIP', '가족', [], /가족|부모님|엄마|아빠/],
    ['RELATIONSHIP', '연인', [], /연인|남자친구|여자친구/],
    ['RELATIONSHIP', '친구', [], /(?:^|\s)친구/],
    ['WORK', '업무', ['일'], /업무|야근|프로젝트/],
    ['RELATIONSHIP', '직장 인간관계', ['회사 인간관계'], /회사 사람|동료|직장 인간관계/]
  ];
  const generic = new Set(['선호도', '음식 선택', '경험', '상황', '일상', '감정', '산책 경험']);
  const norm = value => String(value).normalize('NFKC').toLocaleLowerCase().replace(/\s+/g, '').trim();
  const uid = prefix => prefix + '_' + (root.crypto?.randomUUID?.() || Date.now().toString(36) + Math.random().toString(36).slice(2));
  const clone = value => JSON.parse(JSON.stringify(value));
  function empty() { return {version: 1, domains: clone(domains), claims: [], topics: [], links: [], merges: []}; }
  function canonical(state, id) {
    const seen = new Set();
    let t = state.topics.find(t => t.id === id);
    while (t?.mergedInto) {
      if (seen.has(t.id)) throw new Error('Topic 병합 관계에 순환이 있습니다.');
      seen.add(t.id); t = state.topics.find(v => v.id === t.mergedInto);
    }
    return t;
  }
  function resolve(state, label, parent = null) {
    const matches = state.topics.filter(t => (!parent || canonical(state,t.id)?.parent === parent) && [t.name, ...t.aliases].some(a => norm(a) === norm(label)));
    const resolved = [...new Map(matches.map(t => canonical(state, t.id)).filter(Boolean).map(t => [t.id, t])).values()];
    return resolved.length === 1 ? resolved[0] : null;
  }
  function suggest(state, claim, manual = '') {
    const out = [];
    function add(name, parent, method) {
      const known = resolve(state, name, parent);
      const entry = catalog.find(c => [c[1], ...c[2]].some(a => norm(a) === norm(name)));
      const label = known?.name || entry?.[1] || name.trim();
      if (!label || out.some(t => norm(t.name) === norm(label))) return;
      const proposedParent = known?.parent || entry?.[0] || parent || 'OTHER';
      out.push({name: label, parent: state.domains.some(d => d.id === proposedParent) ? proposedParent : 'OTHER', method});
    }
    if (manual.trim()) {
      manual.split(/[,，\n]/).filter(v => v.trim()).forEach(v => add(v, null, '직접 지정 / 별칭 일치'));
      return out;
    }
    const text = claim.expression || '';
    let entries = catalog.filter(c => c[3].test(text));
    if (entries.some(c => ['굴국밥', '콩나물오징어국밥', '국밥집'].includes(c[1]))) entries = entries.filter(c => c[1] !== '국밥');
    if (entries.some(c => ['재즈', '클래식'].includes(c[1]))) entries = entries.filter(c => c[1] !== '음악');
    const raw = String(claim.topic || '').trim();
    const fieldParents = [...new Set((Array.isArray(claim.historyFields) ? claim.historyFields : []).map(f => fieldDomain[f]).filter(Boolean))];
    if (raw && !generic.has(raw)) add(raw, fieldParents.length === 1 ? fieldParents[0] : null, '원본 Topic / 별칭 일치');
    entries.forEach(c => add(c[1], c[0], '문장 내 대상 규칙'));
    if (!out.length && raw) add(raw, 'OTHER', '분류 검토 필요');
    return out;
  }
  function normalizeClaim(raw) {
    if (!raw || typeof raw !== 'object' || typeof raw.expression !== 'string' || !raw.expression.trim()) throw new Error('각 기억에는 비어 있지 않은 expression 문자열이 필요합니다.');
    if (raw.expression.length > 3000) throw new Error('기억은 3,000자 이내로 입력해주세요.');
    for (const key of ['reason', 'topic']) if (raw[key] != null && typeof raw[key] !== 'string') throw new Error(key + '은 문자열이어야 합니다.');
    let fields = raw.historyFields || [];
    if (typeof fields === 'string') { try { fields = JSON.parse(fields); } catch { throw new Error('historyFields JSON 배열이 올바르지 않습니다.'); } }
    if (!Array.isArray(fields) || !fields.every(v => typeof v === 'string')) throw new Error('historyFields는 문자열 배열이어야 합니다.');
    return {
      id: typeof raw.id === 'string' && raw.id ? raw.id : uid('claim'),
      expression: raw.expression.trim(), reason: raw.reason || '', topic: raw.topic || '',
      sentiment: ['positive', 'negative', 'neutral'].includes(raw.sentiment) ? raw.sentiment : 'neutral',
      profile_type: ['current', 'preference', 'none'].includes(raw.profile_type) ? raw.profile_type : 'none',
      sourceMessageId: typeof raw.sourceMessageId === 'string' ? raw.sourceMessageId : null,
      historyId: typeof raw.historyId === 'string' ? raw.historyId : null,
      mediaId: typeof raw.mediaId === 'string' ? raw.mediaId : null,
      historyFields: fields, createdAt: Number.isFinite(raw.createdAt) ? raw.createdAt : Date.now(),
      origin: typeof raw.origin === 'string' ? raw.origin : 'import'
    };
  }
  function addClaim(state, raw, assignments) {
    const claim = normalizeClaim(raw);
    const existing = state.claims.find(c => c.id === claim.id);
    if (existing) {
      if (existing.expression !== claim.expression || existing.reason !== claim.reason || existing.topic !== claim.topic || existing.sentiment !== claim.sentiment || existing.profile_type !== claim.profile_type) throw new Error('동일한 ID에 다른 내용이 있습니다: ' + claim.id);
      return false;
    }
    const proposed = assignments || suggest(state, claim);
    if (!proposed.length) throw new Error('핵심 Topic을 하나 이상 입력해주세요. 알 수 없는 주제는 미분류로 보존할 수 있습니다.');
    const links = [];
    for (const a of proposed) {
      if (!a.name?.trim() || a.name.length > 120 || !state.domains.some(d => d.id === a.parent)) throw new Error('Topic 이름(120자 이하)과 상위 분류를 확인해주세요.');
      let topic = resolve(state, a.name, a.parent);
      if (!topic) {
        const entry = catalog.find(c => norm(c[1]) === norm(a.name));
        topic = {id: uid('topic'), name: a.name.trim(), parent: a.parent, aliases: entry?.[2].slice() || [], mergedInto: null};
        state.topics.push(topic);
      }
      links.push({claimId: claim.id, topicId: topic.id, method: a.method || '직접 지정'});
    }
    state.claims.push(claim);
    for (const link of links) if (!state.links.some(l => l.claimId === link.claimId && l.topicId === link.topicId)) state.links.push(link);
    return true;
  }
  function merge(state, fromId, toId) {
    const from = canonical(state, fromId), to = canonical(state, toId);
    if (!from || !to || from.id === to.id) throw new Error('서로 다른 Topic을 선택해주세요.');
    const event = {id: uid('merge'), at: Date.now(), from: clone(from), toBefore: clone(to), movedLinks: clone(state.links.filter(l => l.topicId === from.id))};
    to.aliases = [...new Set([...to.aliases, from.name, ...from.aliases])].filter(a => norm(a) !== norm(to.name));
    from.mergedInto = to.id;
    state.links.forEach(l => { if (l.topicId === from.id) l.topicId = to.id; });
    state.links = [...new Map(state.links.map(l => [l.claimId + ':' + l.topicId, l])).values()];
    state.merges.push(event);
  }
  function removeFeelingDomain(state) {
    if (!state.domains.some(d => d.id === 'FEELING')) return false;
    const removed = new Set(state.topics.filter(t => t.parent === 'FEELING').map(t => t.id));
    state.domains = state.domains.filter(d => d.id !== 'FEELING');
    state.topics = state.topics.filter(t => !removed.has(t.id));
    for (const t of state.topics) if (removed.has(t.mergedInto)) t.mergedInto = null;
    state.links = state.links.filter(l => !removed.has(l.topicId));
    state.merges = state.merges.filter(m => !removed.has(m.from?.id) && !removed.has(m.toBefore?.id));
    const unlinked = state.claims.filter(c => !state.links.some(l => l.claimId === c.id));
    if (unlinked.length) {
      let pending = resolve(state, '분류 대기', 'OTHER');
      if (!pending) {
        pending = {id:uid('topic'),name:'분류 대기',parent:'OTHER',aliases:[],mergedInto:null};
        state.topics.push(pending);
      }
      for (const c of unlinked) state.links.push({claimId:c.id,topicId:pending.id,method:'FEELING 제거 · 재분류 대기'});
    }
    return true;
  }
  function validate(raw) {
    if (!raw || raw.version !== 1 || !['domains', 'claims', 'topics', 'links', 'merges'].every(k => Array.isArray(raw[k]))) throw new Error('지원하는 그래프 JSON(version: 1)이 아닙니다.');
    const s = clone(raw);
    if (s.claims.length > 3000 || s.topics.length > 3000 || s.links.length > 15000) throw new Error('한 그래프는 기억 3,000개, Topic 3,000개, 연결 15,000개까지 지원합니다.');
    const di = new Set();
    for (const d of s.domains) {
      if (!d || typeof d.id !== 'string' || !/^[A-Z][A-Z0-9_]{0,39}$/.test(d.id) || di.has(d.id) || typeof d.label !== 'string' || !d.label.trim() || d.label.length > 80 || !['history', 'semantic'].includes(d.source) || !Array.isArray(d.fields) || !d.fields.every(f => typeof f === 'string')) throw new Error('L1 영역 형식이 올바르지 않습니다.');
      di.add(d.id);
    }
    for (const d of domains) if (!di.has(d.id)) throw new Error('기본 L1 영역이 누락되었습니다: ' + d.id);
    s.claims = s.claims.map(normalizeClaim);
    const ci = new Set(s.claims.map(c => c.id)), ti = new Set();
    if (ci.size !== s.claims.length) throw new Error('중복된 기억 ID가 있습니다.');
    for (const t of s.topics) {
      if (!t || typeof t.id !== 'string' || !t.id || ti.has(t.id) || typeof t.name !== 'string' || !t.name.trim() || t.name.length > 120 || !s.domains.some(d => d.id === t.parent) || !Array.isArray(t.aliases) || !t.aliases.every(a => typeof a === 'string' && a.length <= 120)) throw new Error('Topic 형식이 올바르지 않습니다.');
      ti.add(t.id);
    }
    for (const t of s.topics) if (!canonical(s, t.id)) throw new Error('병합 대상 Topic이 없습니다.');
    const keys = new Set();
    for (const l of s.links) {
      if (!ci.has(l.claimId) || !ti.has(l.topicId) || canonical(s, l.topicId)?.id !== l.topicId) throw new Error('기억 연결 대상이 올바르지 않습니다.');
      const key = l.claimId + ':' + l.topicId;
      if (keys.has(key)) throw new Error('중복된 기억 연결이 있습니다.');
      keys.add(key);
    }
    if (s.claims.some(c => !s.links.some(l => l.claimId === c.id))) throw new Error('Topic에 연결되지 않은 기억이 있습니다.');
    return s;
  }
  const api = {domains, groups, fieldDomain, catalog, norm, uid, clone, empty, canonical, resolve, suggest, normalizeClaim, addClaim, merge, removeFeelingDomain, validate};
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  root.MemoryGraph = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
