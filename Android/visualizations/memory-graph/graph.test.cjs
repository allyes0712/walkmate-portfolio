const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const G=require('./graph-core.js'),L=require('./llm.js');
const assign=(name,parent)=>[{name,parent,method:'test'}];
const claim=(id,expression,extra={})=>({id,expression,topic:'',reason:expression,...extra});
test('opposite sentiments share a topic but preserve both evidence records',()=>{
 const s=G.empty();G.addClaim(s,claim('a','비가 좋다',{sentiment:'positive'}),assign('비','WEATHER'));G.addClaim(s,claim('b','비가 싫다',{sentiment:'negative'}),assign('비','WEATHER'));
 assert.equal(s.topics.length,1);assert.equal(s.claims.length,2);assert.equal(s.links.length,2);G.validate(s);
});
test('one memory can link to multiple L1/L2 paths',()=>{
 const s=G.empty();G.addClaim(s,claim('a','더운 날 산책'),[...assign('더위','WEATHER'),...assign('산책','ACTIVITY')]);assert.equal(s.links.length,2);assert.equal(s.claims.length,1);
});
test('merge deduplicates links, preserves claims and redirects old aliases',()=>{
 const s=G.empty();G.addClaim(s,claim('a','날씨'),[...assign('더위','WEATHER'),...assign('열기','WEATHER')]);const [a,b]=s.topics;G.merge(s,b.id,a.id);assert.equal(s.links.length,1);assert.equal(s.claims.length,1);assert.equal(G.resolve(s,'열기').id,a.id);assert.equal(s.merges[0].movedLinks.length,1);G.validate(s);
});
test('import duplicate IDs are idempotent but conflicting source data is rejected',()=>{
 const s=G.empty(),c=claim('a','비');G.addClaim(s,c,assign('비','WEATHER'));assert.equal(G.addClaim(s,c),false);assert.throws(()=>G.addClaim(s,claim('a','다른 내용')),/다른 내용/);
});
const A=require('./atomic-extraction.js');
const topic=(l1,l2)=>({l1,l2});
test('HTML atomic extraction uses the app prompt and preserves its fields',()=>{
 const root=require('node:path').join(__dirname,'../../app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory');
 const prompt=fs.readFileSync(require('node:path').join(root,'memory_extraction.md'),'utf8');
 const system=fs.readFileSync(require('node:path').join(root,'memory_system.md'),'utf8');
 const messages=A.messages(prompt,system,'오늘 너무 더워서 산책하기 힘들더라');
 assert.equal(messages[0].content,system);
 assert.match(messages[1].content,/user_message:\r?\n오늘 너무 더워서 산책하기 힘들더라/);
 assert.match(messages[1].content,/연결된 History 없음/);
 assert.match(A.messages(prompt,system,'{{HISTORY_CONTEXT}}')[1].content,/user_message:\r?\n\{\{HISTORY_CONTEXT\}\}/);
 assert.deepEqual(A.schema.properties.memories.items.required,['expression','reason','topic','historyFields','sentiment','profile_type']);
 const memories=A.validate(A.parse('```json\n{"memories":[{"expression":"오늘 더웠다","reason":"오늘 너무 더워서","topic":"더위","historyFields":["WEATHER","WALK","UNKNOWN","WALK"],"sentiment":"negative","profile_type":"current"}]}\n```'));
 assert.deepEqual(memories[0].historyFields,['WEATHER','WALK']);
 assert.equal(memories[0].sentiment,'negative');
 assert.equal(memories[0].reason,'오늘 너무 더워서');
 assert.equal(memories[0].profile_type,'current');
 assert.deepEqual(A.validate({memories:[]}),[]);
});
test('topic prompt classifies one app-extracted memory without extracting it again',()=>{
 const s=G.empty(),atomic={expression:'오늘 비가 많이 왔다',historyFields:['WEATHER']};
 const source=fs.readFileSync(require('node:path').join(__dirname,'prompt.md'),'utf8');
 const prompt=L.messages(s,atomic,source)[0].content;
 assert.equal(prompt,source.replace('{{EXPRESSION_JSON}}',JSON.stringify(atomic.expression)).replace('{{HISTORY_FIELDS_JSON}}',JSON.stringify(atomic.historyFields)));
 assert.match(prompt,/새로운 memory를 추출하거나 expression을 바꾸지 마세요/);
 assert.deepEqual(L.schema.required,['l1','l2']);
});
test('history field and semantic domains map to canonical L1',()=>{
 const s=G.empty(),known=L.validate(s,topic('weather','비'));
 assert.equal(known.memory.l1,'WEATHER');assert.deepEqual(known.newDomains,[]);
 const created=L.validate(s,topic('반려동물','고양이'));
 assert.equal(created.newDomains[0].label,'반려동물');
 s.domains.push(...created.newDomains);G.addClaim(s,claim('a','고양이와 놀았다'),assign(created.memory.l2,created.memory.l1));G.validate(s);
});
test('two atomic claims become two graph memories with separate profiles',()=>{
 const s=G.empty();
 const extracted=A.validate({memories:[
  {expression:'오늘 더웠다',reason:'오늘 너무 더워서',topic:'더위',historyFields:['WEATHER'],sentiment:'negative',profile_type:'current'},
  {expression:'오늘 산책하기 힘들었다',reason:'산책하기 힘들더라',topic:'산책',historyFields:['WALK'],sentiment:'negative',profile_type:'none'}
 ]});
 const labels=[topic('weather','더위'),topic('activity','산책')];
 extracted.forEach((atomic,i)=>{const classified=L.validate(s,labels[i]).memory;G.addClaim(s,{...atomic,id:String(i)},assign(classified.l2,classified.l1));});
 assert.equal(s.claims.length,2);assert.deepEqual(s.claims.map(c=>c.profile_type),['current','none']);assert.equal(s.claims[0].reason,'오늘 너무 더워서');assert.equal(s.claims[0].topic,'더위');assert.equal(s.claims[0].sentiment,'negative');assert.deepEqual(new Set(s.topics.map(t=>t.parent)),new Set(['WEATHER','ACTIVITY']));G.validate(s);
});
test('shared L2 topic reuses one node and feeling is rejected',()=>{
 const s=G.empty(),label=topic('food','굴국밥');
 for(const [i,text] of ['굴국밥이 좋다','굴국밥이 싫다'].entries()){const m=L.validate(s,label).memory;G.addClaim(s,{...claim(String(i),text),profile_type:'preference'},assign(m.l2,m.l1));}
 assert.equal(s.topics.length,1);assert.equal(s.links.length,2);
 assert.throws(()=>L.validate(s,topic('feeling','힘듦')),/feeling L1/);
 assert.equal(A.validate({memories:[{expression:'비가 왔다',reason:'비가 왔다',topic:'비',profile_type:'long_term'}]})[0].profile_type,'none');
});
test('saved FEELING domain is removed without losing memories',()=>{
 const s=G.empty();s.domains.push({id:'FEELING',label:'feeling',source:'semantic',fields:[]});
 G.addClaim(s,claim('a','더워서 힘들었다'),[...assign('더위','WEATHER'),...assign('힘듦','FEELING')]);
 G.addClaim(s,claim('b','마음이 힘들었다'),assign('힘듦','FEELING'));
 assert.equal(G.removeFeelingDomain(s),true);assert.equal(s.domains.some(d=>d.id==='FEELING'),false);
 assert.deepEqual(s.links.filter(l=>l.claimId==='a').map(l=>s.topics.find(t=>t.id===l.topicId).parent),['WEATHER']);
 assert.deepEqual(s.links.filter(l=>l.claimId==='b').map(l=>s.topics.find(t=>t.id===l.topicId).parent),['OTHER']);
 G.validate(s);
});
test('invalid or identical L1/L2 labels are rejected',()=>{
 const s=G.empty();assert.throws(()=>L.validate(s,topic('','비')),/이름/);
 assert.throws(()=>L.validate(s,topic('weather','weather')),/이름/);
 assert.throws(()=>L.validate(s,{assignments:[]}),/l1과 l2/);
});
test('merge review drops fabricated, cross-domain and distinct catalog concepts',()=>{
 const s=G.empty();G.addClaim(s,claim('a','굴국밥'),assign('굴국밥','FOOD'));G.addClaim(s,claim('b','콩나물오징어국밥'),assign('콩나물오징어국밥','FOOD'));
 const [a,b]=s.topics;assert.deepEqual(L.validateMerge(s,{pairs:[{fromId:a.id,toId:b.id,reason:'둘 다 국밥'},{fromId:'missing',toId:b.id,reason:'추측'}]}),[]);
});
test('source evidence, history fields and HTML-like text round-trip as plain data',()=>{
 const s=G.empty();G.addClaim(s,claim('a','<script>alert(1)</script>',{historyFields:'["WALK"]',sourceMessageId:'msg',profile_type:'current'}),assign('테스트','OTHER'));const restored=G.validate(JSON.parse(JSON.stringify(s)));assert.equal(restored.claims[0].sourceMessageId,'msg');assert.equal(restored.claims[0].expression,'<script>alert(1)</script>');assert.deepEqual(restored.claims[0].historyFields,['WALK']);assert.equal(restored.claims[0].profile_type,'current');
});
test('related but distinct concepts are not automatically merged',()=>{
 const s=G.empty();G.addClaim(s,claim('a','한적한 길'),assign('한적한 길','ROUTE'));G.addClaim(s,claim('b','조용한 길'),assign('조용한 길','ROUTE'));assert.equal(s.topics.length,2);assert.equal(s.merges.length,0);
});
