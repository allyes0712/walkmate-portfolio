(function(){
'use strict';
const G=MemoryGraph,L=MemoryGraphLLM,A=MemoryAtomicExtraction,$=id=>document.getElementById(id);
const boot=JSON.parse($('bootstrap').textContent),KEY='memory-atlas-v1:'+boot.workspaceId;
// An IDE preview (for example localhost:63342) is only a static host, not the LLM relay.
if(['127.0.0.1','localhost'].includes(location.hostname)&&location.port==='8876')$('relay').value=location.origin;
let editingId=null;
let state=G.validate(boot.state),undo=[],selected=null,proposal=null,batchProposal=null,revision=0,request=null,importData=null,l1Plan={selected:[],newDomains:[]};
let view={scale:1,x:0,y:0},sceneHeight=520,visibleClaims=[],drag=null;
const sentiment={positive:'긍정',negative:'부정',neutral:'중립'};
const profileNames={current:'현재 상태',preference:'지속 선호',none:'일반 기억'};
const legacyProfileIds=new Set(boot.state.claims.filter(c=>!Object.hasOwn(c,'profile_type')).map(c=>c.id));
const el=(tag,text,cls)=>{const e=document.createElement(tag);if(text!=null)e.textContent=text;if(cls)e.className=cls;return e;};
const profileTag=type=>el('span','profile_type: '+type+' · '+profileNames[type],'profiletag '+type);
const button=(text,fn,cls)=>{const e=el('button',text,cls);e.type='button';e.onclick=fn;return e;};
function error(e){$('error').textContent=e.message||String(e);$('status').textContent='';}
function status(text){$('error').textContent='';$('status').textContent=text;}
try{const saved=localStorage.getItem(KEY);if(saved)state=G.validate(JSON.parse(saved));if(G.removeFeelingDomain(state)){state=G.validate(state);persist();}}catch(e){error('저장 데이터 복원 실패: '+e.message+' · 초기 그래프를 표시합니다.');}
function persist(){try{localStorage.setItem(KEY,JSON.stringify(state));}catch(e){error('브라우저 저장 공간을 사용할 수 없습니다. 현재 작업은 유지되지만 새로고침 전 JSON으로 내보내세요.');}}
function commit(fn,message){const next=G.clone(state);fn(next);G.removeFeelingDomain(next);const valid=G.validate(next);undo.push(G.clone(state));if(undo.length>20)undo.shift();state=valid;revision++;invalidate();render();status(message);persist();}
function guard(fn){try{return fn();}catch(e){error(e);}}
function activeTopics(){return state.topics.filter(t=>!t.mergedInto);}
function domainLabel(id){return state.domains.find(d=>d.id===id)?.label||id;}
function topicsFor(id){return state.links.filter(l=>l.claimId===id).map(l=>G.canonical(state,l.topicId)).filter(Boolean);}
function topicClaims(id){return state.claims.filter(c=>state.links.some(l=>l.claimId===c.id&&l.topicId===id));}
function fieldClaim(){if(editingId)return G.clone(state.claims.find(c=>c.id===editingId));return {expression:$('expression').value.trim(),reason:$('reason').value.trim(),topic:$('manualTopics').value.trim(),sentiment:$('sentiment').value,profile_type:$('profileType').value,historyFields:$('historyField').value?[$('historyField').value]:[],origin:'manual'};}
function inputFingerprint(){return JSON.stringify(fieldClaim())+revision;}
function fingerprint(){return inputFingerprint()+JSON.stringify(l1Plan);}
function workingState(){return {...state,domains:[...state.domains,...l1Plan.newDomains]};}
function chosenL1(){return [...new Set(l1Plan.selected.filter(id=>workingState().domains.some(d=>d.id===id)))];}
function invalidateL2(){request?.abort();request=null;proposal=null;batchProposal=null;$('addButton').disabled=true;$('assignments').textContent='Gemma로 기억을 추출하거나 L1·L2를 직접 지정하세요.';$('proposalOrigin').textContent='추출 결과 대기';$('extraTopicRow').hidden=false;$('routeL1').disabled=!!editingId;}
function renderL1Plan(){const box=$('l1Selections');box.replaceChildren();if(!l1Plan.selected.length){box.textContent='먼저 L1을 선택하세요.';return;}l1Plan.selected.forEach((id,i)=>{const row=el('div',null,'assignment'),select=el('select');select.setAttribute('aria-label','L1 영역 '+(i+1));const placeholder=el('option','L1을 선택하세요');placeholder.value='';select.append(placeholder);for(const d of workingState().domains){const o=el('option',d.label+(l1Plan.newDomains.some(n=>n.id===d.id)?' (새 영역)':''));o.value=d.id;select.append(o);}select.value=id;select.onchange=()=>{l1Plan.selected[i]=select.value;invalidateL2();renderL1Plan();};row.append(select,button('×',()=>{l1Plan.selected.splice(i,1);l1Plan.newDomains=l1Plan.newDomains.filter(d=>l1Plan.selected.includes(d.id));invalidateL2();renderL1Plan();},'small'));box.append(row);});}
function invalidate(){invalidateL2();l1Plan={selected:[],newDomains:[]};renderL1Plan();}
function showTab(name){for(const n of ['add','detail','domains']){$('tab-'+n).setAttribute('aria-selected',String(n===name));$('panel-'+n).hidden=n!==name;}}
for(const name of ['add','detail','domains'])$('tab-'+name).onclick=()=>showTab(name);
function choose(kind,id){selected={kind,id};showTab('detail');renderDetail();highlight();}
function visible(){const query=G.norm($('search').value),filter=$('domainFilter').value;return state.claims.filter(c=>{const topics=topicsFor(c.id);return (!filter||topics.some(t=>t.parent===filter))&&(!query||G.norm([c.expression,c.reason,c.topic,...topics.flatMap(t=>[t.name,...t.aliases,t.parent,domainLabel(t.parent)])].join(' ')).includes(query));});}
function drawGraph(){
  visibleClaims=visible();const cids=new Set(visibleClaims.map(c=>c.id));
  const topicIds=new Set(state.links.filter(l=>cids.has(l.claimId)).map(l=>l.topicId));
  const topics=activeTopics().filter(t=>topicIds.has(t.id)).sort((a,b)=>domainLabel(a.parent).localeCompare(domainLabel(b.parent),'ko')||a.name.localeCompare(b.name,'ko'));
  const domains=state.domains.filter(d=>topics.some(t=>t.parent===d.id)).sort((a,b)=>a.label.localeCompare(b.label,'ko'));
  const topicOrder=new Map(topics.map((t,i)=>[t.id,i]));
  visibleClaims.sort((a,b)=>Math.min(...topicsFor(a.id).map(t=>topicOrder.get(t.id)??9999))-Math.min(...topicsFor(b.id).map(t=>topicOrder.get(t.id)??9999))||a.createdAt-b.createdAt);
  const shown=visibleClaims.slice(0,100);const shownIds=new Set(shown.map(c=>c.id));
  const shownTopics=topics.filter(t=>state.links.some(l=>l.topicId===t.id&&shownIds.has(l.claimId)));
  const scene=$('scene');scene.replaceChildren();
  sceneHeight=Math.max(440,shown.length*116+90,shownTopics.length*100+90);scene.style.height=sceneHeight+'px';
  const positions=new Map();
  const laneData=[['L1  /  상위 영역',32],['L2  /  세부 TOPIC',342],['L3  /  실제 표현 · MEMORY',682]];
  for(const [label,x] of laneData){const h=el('div',label,'lane');h.style.left=x+'px';scene.append(h);}
  shownTopics.forEach((t,i)=>positions.set(t.id,{x:342,y:75+i*(sceneHeight-155)/Math.max(1,shownTopics.length-1),w:215,h:74,kind:'topic',item:t}));
  shown.forEach((c,i)=>positions.set(c.id,{x:682,y:75+i*(sceneHeight-155)/Math.max(1,shown.length-1),w:315,h:94,kind:'claim',item:c}));
  domains.forEach(d=>{const ps=shownTopics.filter(t=>t.parent===d.id).map(t=>positions.get(t.id));if(ps.length)positions.set('domain:'+d.id,{x:32,y:ps.reduce((s,p)=>s+p.y,0)/ps.length,w:208,h:80,kind:'domain',item:d});});
  const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');svg.setAttribute('width','1050');svg.setAttribute('height',sceneHeight);svg.classList.add('edges');svg.setAttribute('aria-hidden','true');scene.append(svg);
  function edge(a,b){const p=positions.get(a),q=positions.get(b);if(!p||!q)return;const path=document.createElementNS(svg.namespaceURI,'path'),x=p.x+p.w,y=p.y+p.h/2,u=q.x,v=q.y+q.h/2;path.setAttribute('d',`M${x},${y} C${x+80},${y} ${u-80},${v} ${u},${v}`);path.classList.add('edge');path.dataset.from=a;path.dataset.to=b;svg.append(path);}
  shownTopics.forEach(t=>edge('domain:'+t.parent,t.id));state.links.filter(l=>shownIds.has(l.claimId)).forEach(l=>edge(l.topicId,l.claimId));
  for(const [id,p] of positions){const n=button('',()=>choose(p.kind,p.item.id),'node '+p.kind+(p.kind==='domain'?' '+p.item.source:'')+(p.kind==='claim'?' '+p.item.sentiment:''));n.dataset.node=id;n.style.left=p.x+'px';n.style.top=p.y+'px';n.style.width=p.w+'px';n.style.height=p.h+'px';
    if(p.kind==='domain'){n.append(el('span',p.item.source==='history'?'HISTORY FIELD':'SEMANTIC DOMAIN','type'),el('span',p.item.label,'name'),el('span',p.item.fields.length?'연결 필드: '+p.item.fields.join(', '):'동적으로 생성된 의미 영역','sub'));}
    if(p.kind==='topic'){n.append(el('span',p.item.name,'name'),el('span',topicClaims(id).length+'개 기억 · '+p.item.aliases.length+'개 별칭','sub'));}
    if(p.kind==='claim'){const short=p.item.expression.length>46?p.item.expression.slice(0,46)+'…':p.item.expression;n.append(profileTag(p.item.profile_type),el('span',short,'name'),el('span',p.item.origin==='device'?'기기 기록':'추가한 기억','sub'));n.setAttribute('aria-label',p.item.expression+' · profile_type: '+p.item.profile_type);}
    scene.append(n);
  }
  $('emptyGraph').hidden=shown.length>0;
  $('listCount').textContent=visibleClaims.length+'개 기억'+(visibleClaims.length>100?' · 그래프와 목록은 앞 100개 표시, 검색으로 좁혀주세요':'');
  const list=$('memoryList');list.replaceChildren();
  shown.forEach((c,i)=>{const b=button('',()=>choose('claim',c.id),'memoryitem');b.append(el('span',String(i+1).padStart(2,'0')+' / '+new Date(c.createdAt).toLocaleDateString('ko-KR'),'number'),profileTag(c.profile_type),el('span',c.expression,'text'),el('span',topicsFor(c.id).map(t=>domainLabel(t.parent)+' → '+t.name).join(' / '),'trail'));list.append(b);});
  highlight();
}
function highlight(){
  const key=selected?(selected.kind==='domain'?'domain:':'')+selected.id:null,related=new Set(key?[key]:[]);
  if(selected?.kind==='claim')topicsFor(selected.id).forEach(t=>{related.add(t.id);related.add('domain:'+t.parent);});
  if(selected?.kind==='topic'){const t=G.canonical(state,selected.id);if(t){related.add('domain:'+t.parent);topicClaims(t.id).forEach(c=>related.add(c.id));}}
  if(selected?.kind==='domain')activeTopics().filter(t=>t.parent===selected.id).forEach(t=>{related.add(t.id);topicClaims(t.id).forEach(c=>related.add(c.id));});
  document.querySelectorAll('[data-node]').forEach(n=>{n.classList.toggle('selected',n.dataset.node===key);n.classList.toggle('dim',!!key&&!related.has(n.dataset.node));});
  document.querySelectorAll('.edge').forEach(e=>e.classList.toggle('active',related.has(e.dataset.from)&&related.has(e.dataset.to)));
}
function transform(){const s=$('scene');s.style.transform=`translate(${view.x}px,${view.y}px) scale(${view.scale})`;}
function fit(){const c=$('canvas');view.scale=Math.min(1,(c.clientWidth-20)/1050,(c.clientHeight-25)/sceneHeight);view.x=(c.clientWidth-1050*view.scale)/2;view.y=(c.clientHeight-sceneHeight*view.scale)/2;transform();}
function zoom(f,cx=$('canvas').clientWidth/2,cy=$('canvas').clientHeight/2){const old=view.scale,next=Math.max(.15,Math.min(2.5,old*f));view.x=cx-(cx-view.x)*next/old;view.y=cy-(cy-view.y)*next/old;view.scale=next;transform();}
$('fit').onclick=()=>{selected=null;highlight();fit();};$('zoomIn').onclick=()=>zoom(1.2);$('zoomOut').onclick=()=>zoom(1/1.2);
$('canvas').addEventListener('wheel',e=>{e.preventDefault();const r=$('canvas').getBoundingClientRect();zoom(e.deltaY<0?1.1:1/1.1,e.clientX-r.left,e.clientY-r.top);},{passive:false});
$('canvas').onpointerdown=e=>{if(e.target.closest('button'))return;drag={x:e.clientX,y:e.clientY,vx:view.x,vy:view.y};$('canvas').setPointerCapture(e.pointerId);$('canvas').classList.add('dragging');};
$('canvas').onpointermove=e=>{if(!drag)return;view.x=drag.vx+e.clientX-drag.x;view.y=drag.vy+e.clientY-drag.y;transform();};
$('canvas').onpointerup=$('canvas').onpointercancel=()=>{drag=null;$('canvas').classList.remove('dragging');};
new ResizeObserver(()=>fit()).observe($('canvas'));
function domainSelect(value,domains=state.domains){const s=el('select');for(const d of domains){const o=el('option',d.label+(d.source==='semantic'?' · 의미 영역':''));o.value=d.id;s.append(o);}s.value=value;return s;}
function renderDetail(){
 const box=$('detail');box.className='';box.replaceChildren();if(!selected){box.append(el('p','노드를 선택하면 원문 근거와 연결 경로를 확인할 수 있습니다.','empty'));return;}
 if(selected.kind==='claim'){
  const c=state.claims.find(c=>c.id===selected.id);if(!c){selected=null;return renderDetail();}
  box.append(el('span','L3 · ATOMIC MEMORY','badge'),profileTag(c.profile_type),el('p',c.expression,'detailtext'),el('h3','원문 근거'),el('div',c.reason||'원문 근거가 입력되지 않았습니다.','evidence'),el('h3','연결된 Topic'));
  const chips=el('div',null,'chips');topicsFor(c.id).forEach(t=>chips.append(button(domainLabel(t.parent)+' → '+t.name,()=>choose('topic',t.id))));box.append(chips);
  const dl=el('dl',null,'meta');for(const [k,v] of [['원본 Topic',c.topic||'미지정'],['profile_type',c.profile_type+' · '+profileNames[c.profile_type]],['평가',sentiment[c.sentiment]],['History field',c.historyFields.join(', ')||'없음'],['History ID',c.historyId||'없음'],['Source ID',c.sourceMessageId||'직접 입력'],['생성 시각',new Date(c.createdAt).toLocaleString('ko-KR')]])dl.append(el('dt',k),el('dd',v));box.append(dl);
  const rules=el('details');rules.append(el('summary','분류 근거'));state.links.filter(l=>l.claimId===c.id).forEach(l=>rules.append(el('p',G.canonical(state,l.topicId)?.name+': '+l.method,'hint')));box.append(rules);
  box.append(button('이 기억의 Topic 다시 분류',()=>{
    editingId=c.id;$('expression').value=c.expression;$('reason').value=c.reason;$('sentiment').value=c.sentiment;$('profileType').value=c.profile_type;$('historyField').value=c.historyFields[0]||'';$('manualTopics').value='';
    for(const id of ['expression','reason','sentiment','profileType','historyField'])$(id).disabled=true;
    $('addButton').textContent='원본 기억을 유지하고 연결 갱신';$('cancelEdit').hidden=false;$('manualEntry').open=true;invalidate();showTab('add');status('기억 원문을 유지하고 Topic 연결만 갱신합니다.');
  },'small'));
  box.append(button('이 기억 삭제',()=>guard(()=>commit(s=>{s.claims=s.claims.filter(v=>v.id!==c.id);s.links=s.links.filter(l=>l.claimId!==c.id);selected=null;},'기억을 삭제했습니다. 되돌리기로 복원할 수 있습니다.')),'small danger'));
 }else if(selected.kind==='topic'){
  const t=G.canonical(state,selected.id);if(!t){selected=null;return renderDetail();}selected.id=t.id;
  box.append(el('span','L2 · CANONICAL TOPIC','badge'),el('p',t.name,'detailtext'),el('p',topicClaims(t.id).length+'개 기억 · 별칭: '+(t.aliases.join(', ')||'없음'),'hint'));
  const label=el('label','상위 영역 L1'),s=domainSelect(t.parent);s.setAttribute('aria-label','Topic 상위 영역');label.append(s);box.append(label,button('L1 변경',()=>guard(()=>commit(next=>{next.topics.find(v=>v.id===t.id).parent=s.value;},'Topic의 상위 영역을 변경했습니다.')),'small'));
  const aLabel=el('label','동일 개념 별칭 추가'),input=el('input');input.placeholder='예: 무더위';input.maxLength=120;aLabel.append(input);box.append(aLabel,button('별칭 저장',()=>guard(()=>{const a=input.value.trim();if(!a)throw Error('별칭을 입력해주세요.');const other=G.resolve(state,a);if(other&&other.id!==t.id)throw Error('다른 Topic이 사용하는 이름입니다. 병합 기능을 사용하세요.');commit(next=>{const v=next.topics.find(v=>v.id===t.id);if(![v.name,...v.aliases].some(x=>G.norm(x)===G.norm(a)))v.aliases.push(a);},'별칭을 저장했습니다.');}),'small'));
  box.append(el('h3','같은 개념으로 병합'),el('p','이 Topic의 모든 기억을 대상 Topic에 연결합니다. 원본 기억은 보존되며, 되돌릴 수 있습니다.','hint'));
  const target=el('select');target.setAttribute('aria-label','병합 대상 Topic');target.append(el('option','대상 Topic 선택'));target.firstChild.value='';activeTopics().filter(v=>v.id!==t.id).forEach(v=>{const o=el('option',domainLabel(v.parent)+' / '+v.name);o.value=v.id;target.append(o);});box.append(target,button('선택한 Topic으로 병합',()=>guard(()=>{if(!target.value)throw Error('병합 대상을 선택해주세요.');commit(next=>{G.merge(next,t.id,target.value);selected={kind:'topic',id:target.value};},'Topic을 병합했습니다. 원본 표현과 병합 이력을 보존했습니다.');}),'small'));
  box.append(el('h3','근거 기억'));const list=el('div',null,'stack');topicClaims(t.id).forEach(c=>list.append(button(c.expression,()=>choose('claim',c.id))));box.append(list);
 }else{
  const d=state.domains.find(d=>d.id===selected.id);if(!d){selected=null;return renderDetail();}box.append(el('span','L1 · '+(d.source==='history'?'HISTORY FIELD':'SEMANTIC DOMAIN'),'badge'),el('p',d.label,'detailtext'),el('p',d.fields.length?'연결 History field: '+d.fields.join(', '):'History field 외의 의미 영역입니다.','hint'),el('p','내부 연결 ID: '+d.id,'hint'));
  const list=el('div',null,'stack');activeTopics().filter(t=>t.parent===d.id).forEach(t=>list.append(button(t.name+' · '+topicClaims(t.id).length+'개 기억',()=>choose('topic',t.id))));box.append(list);
 }
}
function renderDomains(){const box=$('domainList');box.replaceChildren();for(const d of state.domains){const e=el('div',null,'domainentry'),text=el('div',d.label);text.append(el('small',d.source==='history'?'History: '+d.fields.join(', '):'의미 영역'));e.append(text,button(String(activeTopics().filter(t=>t.parent===d.id).length)+'개 Topic',()=>choose('domain',d.id),'small'));box.append(e);}}
function render(){
 const topics=activeTopics().filter(t=>topicClaims(t.id).length);$('domainCount').textContent=new Set(topics.map(t=>t.parent)).size;$('topicCount').textContent=topics.length;$('claimCount').textContent=state.claims.length;$('linkCount').textContent=state.links.length;$('sourceLabel').textContent=boot.source;$('undo').disabled=!undo.length;
 for(const type of Object.keys(profileNames))$(type+'Count').textContent=state.claims.filter(c=>c.profile_type===type).length;
 $('profileNote').hidden=!state.claims.some(c=>legacyProfileIds.has(c.id));
 const old=$('domainFilter').value;$('domainFilter').replaceChildren();const all=el('option','모든 영역');all.value='';$('domainFilter').append(all);for(const d of state.domains){const o=el('option',d.label);o.value=d.id;$('domainFilter').append(o);}$('domainFilter').value=old;
 drawGraph();renderDetail();renderDomains();fit();
}
function preview(){
 const box=$('assignments');box.replaceChildren();if(!proposal)return;
 $('extraTopicRow').hidden=false;
 const domains=workingState().domains.filter(d=>chosenL1().includes(d.id));
 proposal.assignments.forEach((a,i)=>{const row=el('div',null,'assignment'),name=el('span',a.name),select=domainSelect(a.parent,domains);select.setAttribute('aria-label',a.name+'의 상위 영역');const known=G.resolve(state,a.name,a.parent);select.disabled=!!known;select.onchange=()=>{a.parent=select.value;a.method+=' · L1 직접 수정';};row.append(name,select,button('×',()=>{proposal.assignments.splice(i,1);preview();},'small'));row.lastChild.setAttribute('aria-label',a.name+' 연결 제외');box.append(row);const reason=el('p',a.method,'hint');box.append(reason);});
 $('addButton').disabled=!proposal.assignments.length;$('proposalOrigin').textContent=proposal.origin;
}
function previewBatch(){
 const box=$('assignments');box.replaceChildren();if(!batchProposal)return;
 $('extraTopicRow').hidden=true;
 if(!batchProposal.memories.length)box.append(el('p','저장할 정보가 추출되지 않았습니다. 다른 발화를 입력하거나 직접 지정하세요.','hint'));
 batchProposal.memories.forEach((memory,i)=>{
  const card=el('div',null,'extracted-memory');card.append(el('strong','Memory '+(i+1)));
  card.append(el('p','원문 근거: '+memory.reason+' · 원본 Topic: '+memory.topic+' · '+sentiment[memory.sentiment]+' · History '+(memory.historyFields.join(', ')||'없음'),'hint'));
  const expression=el('textarea');expression.value=memory.expression;expression.maxLength=3000;expression.setAttribute('aria-label','Memory '+(i+1)+' 표현');expression.oninput=()=>{memory.expression=expression.value;};card.append(expression);
  const row=el('div',null,'formrow'),domain=domainSelect(memory.l1,[...state.domains,...batchProposal.newDomains]);domain.setAttribute('aria-label','Memory '+(i+1)+' L1');domain.onchange=()=>{memory.l1=domain.value;};
  const topic=el('input');topic.value=memory.l2;topic.maxLength=120;topic.setAttribute('aria-label','Memory '+(i+1)+' L2');topic.oninput=()=>{memory.l2=topic.value;};
  const profile=el('select');profile.setAttribute('aria-label','Memory '+(i+1)+' profile_type');for(const [value,label] of Object.entries(profileNames)){const option=el('option',value+' · '+label);option.value=value;profile.append(option);}profile.value=memory.profile_type;profile.onchange=()=>{memory.profile_type=profile.value;};
  const l1Label=el('label','L1');l1Label.append(domain);const l2Label=el('label','L2');l2Label.append(topic);row.append(l1Label,l2Label);const profileLabel=el('label','profile_type');profileLabel.append(profile);card.append(row,profileLabel,button('이 Memory 제외',()=>{batchProposal.memories.splice(i,1);previewBatch();},'small'));box.append(card);
 });
 $('addButton').disabled=!batchProposal.memories.length;$('proposalOrigin').textContent=batchProposal.origin+' · '+batchProposal.memories.length+'건 검토 중';
}
async function relay(path,body,signal){const url=new URL($('relay').value);if(!['127.0.0.1','localhost','[::1]'].includes(url.hostname)||url.protocol!=='http:'||url.username||url.password)throw Error('연결 서버는 로컬 HTTP 주소만 사용할 수 있습니다.');let r;try{r=await fetch(url.origin+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({backend:$('backend').value,port:Number($('llmPort').value),...body}),signal});}catch(e){if(e.name==='AbortError'||e.name==='TimeoutError')throw e;throw Error('Memory Atlas 서버 연결에 실패했습니다. 연결 서버 주소와 serve.py 실행 상태를 확인해주세요.');}const bodyText=await r.text();let data;try{data=JSON.parse(bodyText);}catch{throw Error(url.origin+path+'에서 JSON 대신 HTML 또는 다른 형식이 반환됐습니다. 연결 서버 주소가 serve.py 주소인지 확인해주세요.');}if(!r.ok)throw Error(data.error||'로컬 연결 서버 오류');return data;}
$('connect').onclick=async()=>{
 const b=$('connect'),picker=$('installedModels');b.disabled=true;$('connectionStatus').textContent='로컬 모델 목록 확인 중…';
 try{
  const data=await relay('/llm/models',{},AbortSignal.timeout(10000));$('models').replaceChildren();picker.replaceChildren();const placeholder=el('option','설치 모델 선택');placeholder.value='';picker.append(placeholder);
  for(const m of data.models){const hint=el('option');hint.value=m;$('models').append(hint);const option=el('option',m);option.value=m;picker.append(option);}
  if(!data.models.length){const option=el('option','설치된 모델 없음');option.value='';picker.append(option);}
  const available=data.models.includes($('model').value);
  picker.value=available?$('model').value:'';
  $('connectionStatus').textContent=available?'설치 확인됨 · 추출·분류 모두 '+$('model').value:'선택한 '+$('model').value+' 모델이 설치 목록에 없습니다.';
  status('로컬 모델 목록을 확인했습니다.');
 }catch(e){picker.replaceChildren();const option=el('option','연결 실패');option.value='';picker.append(option);$('connectionStatus').textContent='연결 실패 · Memory Atlas 서버와 Ollama를 확인해주세요.';error(e);}
 finally{b.disabled=false;}
};
$('installedModels').onchange=()=>{if($('installedModels').value){$('model').value=$('installedModels').value;invalidate();$('connectionStatus').textContent='선택됨 · 추출·분류 모두 '+$('model').value;}};
$('backend').onchange=()=>{invalidate();$('llmPort').value=$('backend').value==='ollama'?11434:8080;};
for(const id of ['expression','reason','sentiment','profileType','historyField','model','llmPort','relay'])$(id).addEventListener('input',invalidate);
$('manualTopics').addEventListener('input',invalidateL2);
$('routeL1').onclick=async()=>{
 try{
  if(editingId)throw Error('기존 기억은 L1·L2 직접 지정으로 연결을 수정해주세요.');
  const utterance=$('expression').value.trim();if(!utterance)throw Error('사용자 발화를 입력해주세요.');invalidate();const token=inputFingerprint(),controller=new AbortController();request=controller;const timer=setTimeout(()=>controller.abort(),600000);$('routeL1').disabled=true;const model=$('model').value.trim();status('로컬 '+model+'가 앱의 atomic memory 규칙으로 발화를 추출하고 있습니다…');
  try{
   const messages=A.messages(boot.atomicPrompt,boot.atomicSystemPrompt,utterance);let result,atomic;
   for(let attempt=0;attempt<3;attempt++){
    result=await relay('/llm/chat',{model,messages,schema:A.schema},controller.signal);if(token!==inputFingerprint())return;
    try{atomic=A.validate(A.parse(result.content));break;}catch(e){if(attempt===2)throw e;messages.push({role:'assistant',content:result.content},{role:'user',content:'검증 오류: '+e.message+' 앱의 atomic memory JSON 형식으로 수정하여 반환하세요.'});status('Atomic 추출 응답 수정 요청 중… '+(attempt+1)+'/2');}
   }
   const memories=[],newDomains=[];
   for(const [index,claim] of atomic.entries()){
    status(`Atomic memory ${atomic.length}건 추출 · ${index+1}/${atomic.length} L1·L2 분류 중…`);
    const working={...state,domains:[...state.domains,...newDomains]};
    const topicMessages=L.messages(working,claim,boot.topicPrompt);
    let classified,topicResult;
    for(let attempt=0;attempt<3;attempt++){
     topicResult=await relay('/llm/chat',{model,messages:topicMessages,schema:L.schema},controller.signal);if(token!==inputFingerprint())return;
     try{classified=L.validate(working,L.parse(topicResult.content));break;}catch(e){if(attempt===2)throw e;topicMessages.push({role:'assistant',content:topicResult.content},{role:'user',content:'검증 오류: '+e.message+' l1, l2 JSON 객체만 다시 반환하세요.'});}
    }
    newDomains.push(...classified.newDomains);
    memories.push({...claim,...classified.memory,profile_type:claim.profile_type});
   }
   batchProposal={memories,newDomains,origin:result.model,token:inputFingerprint()};previewBatch();status(memories.length?'Atomic 기억과 주제·Profile을 확인한 뒤 저장하세요. 아직 저장하지 않았습니다.':'앱 추출 규칙상 저장할 정보가 없습니다.');
  }finally{clearTimeout(timer);if(request===controller){request=null;$('routeL1').disabled=false;}}
 }catch(e){if(e.name==='AbortError')status('분류가 취소되었거나 제한 시간을 초과했습니다.');else error(e);}
};
$('addL1Choice').onclick=()=>{l1Plan.selected.push('');invalidateL2();renderL1Plan();};
$('addNewL1').onclick=()=>guard(()=>{const id=$('newL1Id').value.trim().toUpperCase(),label=$('newL1Name').value.trim();if(!/^[A-Z][A-Z0-9_]{0,39}$/.test(id)||!label)throw Error('새 L1의 영문 ID와 표시 이름을 입력해주세요.');if(id==='FEELING')throw Error('FEELING L1은 사용하지 않습니다.');if(workingState().domains.some(d=>d.id===id))throw Error('이미 있는 L1입니다. 기존 L1 선택에서 골라주세요.');l1Plan.newDomains.push({id,label,source:'semantic',fields:[]});l1Plan.selected.push(id);$('newL1Id').value='';$('newL1Name').value='';invalidateL2();renderL1Plan();status('새 L1을 선택했습니다. 기억을 저장할 때 그래프에 함께 추가됩니다.');});
function manualAssignments(claim,value){const selected=chosenL1();if(!selected.length)throw Error('먼저 L1을 하나 이상 선택해주세요.');return G.suggest(workingState(),claim,value).map(a=>{const known=G.resolve(state,a.name,a.parent),parent=selected.includes(a.parent)?a.parent:selected.length===1?selected[0]:'';if(!parent)throw Error('Topic '+a.name+'의 L1을 정하려면 하나의 L1만 선택하거나 L2 추출을 사용해주세요.');if(known&&known.parent!==parent)throw Error('기존 Topic '+a.name+'은 '+domainLabel(known.parent)+'에 있습니다. 해당 L1을 선택해주세요.');return {...a,parent};});}
$('addExtra').onclick=()=>guard(()=>{
 if(!proposal)throw Error('먼저 Gemma 분류 또는 직접 지정을 진행해주세요.');
 const value=$('extraTopic').value.trim();if(!value)throw Error('추가할 Topic을 입력해주세요.');
 for(const a of manualAssignments(fieldClaim(),value))if(!proposal.assignments.some(v=>G.norm(v.name)===G.norm(a.name)&&v.parent===a.parent))proposal.assignments.push(a);
 $('extraTopic').value='';preview();status('빠진 Topic을 제안에 추가했습니다. L1을 확인해주세요.');
});
$('manual').onclick=()=>guard(()=>{const claim=G.normalizeClaim(fieldClaim()),manual=$('manualTopics').value.trim();if(!manual)throw Error('직접 지정할 L2 Topic을 입력해주세요.');invalidateL2();proposal={assignments:manualAssignments(claim,manual),origin:'직접 지정 · 정확한 이름/별칭 재사용',token:fingerprint()};preview();status('L1과 L2 연결을 확인한 뒤 저장하세요.');});
$('addForm').onsubmit=e=>{e.preventDefault();guard(()=>{
 if(batchProposal){
  if(batchProposal.token!==inputFingerprint())throw Error('입력이 바뀌었습니다. 다시 추출해주세요.');
  const checked=batchProposal.memories.map(m=>{
   if(!m.expression.trim())throw Error('Memory 표현을 입력해주세요.');
   const domain=[...state.domains,...batchProposal.newDomains].find(d=>d.id===m.l1);
   if(!domain)throw Error('Memory의 L1 영역이 없습니다.');
   const classified=L.validate({...state,domains:[...state.domains,...batchProposal.newDomains]},{l1:m.l1,l2:m.l2,profile_type:m.profile_type});
   return {...m,expression:m.expression.trim(),...classified.memory};
  });
  if(!checked.length)throw Error('저장할 Memory가 없습니다.');
  commit(s=>{s.domains.push(...batchProposal.newDomains.filter(d=>checked.some(m=>m.l1===d.id)));for(const m of checked)G.addClaim(s,{expression:m.expression,reason:m.reason,topic:m.topic,profile_type:m.profile_type,sentiment:m.sentiment,historyFields:m.historyFields,origin:batchProposal.origin},[{name:m.l2,parent:m.l1,method:'앱 Atomic 추출 → L1·L2·Profile 분류'}]);},checked.length+'개 기억을 그래프에 저장했습니다.');
  finishEdit();showTab('add');return;
 }
 if(!proposal||proposal.token!==fingerprint())throw Error('현재 입력을 다시 분류해주세요.');if(!chosenL1().length||proposal.assignments.some(a=>!chosenL1().includes(a.parent)))throw Error('L2의 상위 영역을 선택한 L1에서 골라주세요.');const p=G.clone(proposal),claim=fieldClaim(),newDomains=G.clone(l1Plan.newDomains.filter(d=>chosenL1().includes(d.id)));if(!editingId)claim.origin=p.origin;commit(s=>{s.domains.push(...newDomains);if(editingId){s.claims=s.claims.filter(c=>c.id!==editingId);s.links=s.links.filter(l=>l.claimId!==editingId);}G.addClaim(s,claim,p.assignments);},editingId?'원본 기억의 Topic 연결을 갱신했습니다.':'새 기억을 그래프에 연결하고 저장했습니다.');finishEdit();showTab('add');});};
function finishEdit(){editingId=null;for(const id of ['expression','reason','sentiment','profileType','historyField'])$(id).disabled=false;$('addForm').reset();$('addButton').textContent='기억 추가하고 연결하기';$('cancelEdit').hidden=true;invalidate();}
$('cancelEdit').onclick=finishEdit;
$('findMerges').onclick=async()=>{const b=$('findMerges'),box=$('mergeCandidates');b.disabled=true;box.replaceChildren();status('Gemma가 같은 개념의 Topic을 검토하고 있습니다…');try{
 const r=await relay('/llm/chat',{model:$('model').value.trim(),messages:L.mergeMessages(state),schema:L.mergeSchema},AbortSignal.timeout(190000));const pairs=L.validateMerge(state,L.parse(r.content));
 if(!pairs.length){box.append(el('p','확실한 병합 후보가 없습니다.','hint'));status('검토가 끝났습니다.');return;}
 for(const m of pairs){const from=G.canonical(state,m.fromId),to=G.canonical(state,m.toId),row=el('div');row.append(el('p',from.name+' → '+to.name+' · '+m.reason,'hint'),button('이 두 Topic 병합',()=>guard(()=>{commit(next=>G.merge(next,m.fromId,m.toId),'동일 개념 Topic을 병합했습니다.');row.remove();}),'small'));box.append(row);}status(pairs.length+'개 병합 후보를 확인해주세요.');
 }catch(e){error(e);}finally{b.disabled=false;}};
$('domainForm').onsubmit=e=>{e.preventDefault();guard(()=>{const id=$('domainId').value.trim().toUpperCase(),label=$('domainName').value.trim();if(!/^[A-Z][A-Z0-9_]{0,39}$/.test(id)||!label)throw Error('영문 영역 ID와 표시 이름을 확인해주세요.');if(id==='FEELING')throw Error('FEELING L1은 사용하지 않습니다.');if(state.domains.some(d=>d.id===id))throw Error('이미 있는 L1 영역입니다.');commit(s=>s.domains.push({id,label,source:'semantic',fields:[]}),'새 L1 의미 영역을 추가했습니다.');$('domainForm').reset();});};
$('undo').onclick=()=>{if(!undo.length)return;state=undo.pop();revision++;selected=null;finishEdit();render();status('마지막 변경을 되돌렸습니다.');persist();};
$('search').oninput=$('domainFilter').onchange=()=>{selected=null;drawGraph();fit();};
const examples={weather:['오늘 너무 더워서 산책하기 힘들었어','negative','WEATHER'],rain:['비 오는 날 재즈를 들으니 좋았어','positive','MEDIA'],family:['가족과 함께 시간을 보내서 좋았다','positive','']};
document.querySelectorAll('[data-example]').forEach(b=>b.onclick=()=>{const [text,sent,field]=examples[b.dataset.example];finishEdit();$('expression').value=text;$('reason').value=text;$('sentiment').value=sent;$('historyField').value=field;$('manualTopics').value='';invalidate();$('expression').focus();});
function download(name,text,type){const url=URL.createObjectURL(new Blob([text],{type})),a=el('a');a.href=url;a.download=name;document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);}
$('exportButton').onclick=()=>download('memory-graph.json',JSON.stringify(state,null,2),'application/json');
$('htmlButton').onclick=()=>{const copy=document.documentElement.cloneNode(true);copy.querySelector('#bootstrap').textContent=JSON.stringify({...boot,workspaceId:G.uid('export'),state}).replace(/</g,'\\u003c');copy.querySelector('#scene').replaceChildren();copy.querySelector('#memoryList').replaceChildren();copy.querySelector('#detail').replaceChildren();copy.querySelector('#importPreview').replaceChildren();copy.querySelector('#importPreview').hidden=true;for(const id of ['expression','reason','sentiment','profileType','historyField'])copy.querySelector('#'+id).disabled=false;copy.querySelector('#cancelEdit').hidden=true;copy.querySelector('#addButton').textContent='기억 추가하고 연결하기';download('memory-graph.html','<!doctype html>\n'+copy.outerHTML,'text/html');};
$('importButton').onclick=()=>$('fileInput').click();
$('fileInput').onchange=async()=>{const file=$('fileInput').files[0];if(!file)return;try{if(file.size>8_000_000)throw Error('JSON 파일은 8MB 이하여야 합니다.');const contents=await file.text();let raw;try{raw=JSON.parse(contents);}catch{throw Error(/^\s*</.test(contents)?'HTML 파일은 JSON 불러오기에 사용할 수 없습니다. HTML은 브라우저에서 열고, 그래프 데이터 복원에는 JSON 내보내기로 저장한 .json 파일을 선택해주세요.':'올바른 JSON 파일을 선택해주세요.');}const box=$('importPreview');box.replaceChildren();
 if(raw.version===1){const checked=G.validate(raw);importData={kind:'graph',data:checked};box.append(el('strong','그래프 복원 · '+checked.claims.length+'개 기억'),el('p','현재 그래프를 이 파일의 Topic·연결·병합 이력으로 교체합니다. 되돌리기로 복원할 수 있습니다.'));}
 else if(Array.isArray(raw.memories)&&raw.memories.some(m=>m&&('l1' in m||'l2' in m||'profile_type' in m))){const checked={newDomains:[],memories:[]};for(const item of raw.memories){if(typeof item.expression!=='string'||!item.expression.trim())throw Error('가져올 memory에 expression이 필요합니다.');const classified=L.validate({...state,domains:[...state.domains,...checked.newDomains]},item);checked.newDomains.push(...classified.newDomains);checked.memories.push({...item,expression:item.expression.trim(),...classified.memory});}importData={kind:'extracted',data:checked};box.append(el('strong','분류된 기억 가져오기 · '+checked.memories.length+'건'),el('p','각 memory의 L1·L2와 Profile을 그대로 사용해 그래프에 연결합니다.'));}
 else{const rows=Array.isArray(raw)?raw:raw.memories||raw.claims;if(!Array.isArray(rows)||rows.length>3000)throw Error('기억 배열 또는 그래프 JSON을 선택해주세요.');const claims=rows.map(G.normalizeClaim);importData={kind:'claims',data:claims};box.append(el('strong','Atomic memory 가져오기 · '+claims.length+'건'),el('p','원본 Topic을 OTHER에 연결해 우선 보존합니다. 기억을 선택하고 ‘이 기억의 Topic 다시 분류’로 직접 분류를 진행하세요.'));}
 box.append(button(importData.kind==='graph'?'그래프 복원하기':'기억 추가하기',()=>guard(()=>{const payload=importData;commit(s=>{if(payload.kind==='graph'){Object.assign(s,payload.data);}else if(payload.kind==='extracted'){s.domains.push(...payload.data.newDomains);for(const m of payload.data.memories)G.addClaim(s,{...m,origin:'import'},[{name:m.l2,parent:m.l1,method:'JSON memories 가져오기'}]);}else for(const c of payload.data)G.addClaim(s,c,[{name:c.topic||'분류 대기',parent:'OTHER',method:'가져오기 · LLM 분류 전'}]);selected=null;},'JSON 데이터를 반영했습니다.');finishEdit();box.hidden=true;importData=null;}),'primary'),button('취소',()=>{box.hidden=true;importData=null;}));box.hidden=false;
 }catch(e){error(e);}finally{$('fileInput').value='';}};
invalidate();render();if(['127.0.0.1','localhost'].includes(location.hostname))$('connect').click();
})();
