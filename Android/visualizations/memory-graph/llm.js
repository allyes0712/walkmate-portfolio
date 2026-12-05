(function(root) {
  'use strict';
  const G = root.MemoryGraph || (typeof require === 'function' ? require('./graph-core.js') : null);
  const schema={type:'object',additionalProperties:false,required:['l1','l2'],properties:{l1:{type:'string'},l2:{type:'string'}}};
  function messages(state,claim,promptTemplate){
    if(typeof promptTemplate!=='string'||!promptTemplate.includes('{{EXPRESSION_JSON}}')||!promptTemplate.includes('{{HISTORY_FIELDS_JSON}}'))throw Error('주제 분류 프롬프트를 불러오지 못했습니다.');
    const prompt=promptTemplate.replace(/\{\{EXPRESSION_JSON\}\}|\{\{HISTORY_FIELDS_JSON\}\}/g,token=>
      token==='{{EXPRESSION_JSON}}'?JSON.stringify(claim.expression):JSON.stringify(claim.historyFields||[]));
    return [{role:'user',content:prompt}];
  }
  function parse(text){
    if(typeof text!=='string')throw new Error('LLM 응답에 텍스트가 없습니다.');
    const cleaned=text.replace(/<think>[\s\S]*?<\/think>/g,'').replace(/^\s*```(?:json)?\s*/,'').replace(/\s*```\s*$/,'').trim();
    try{return JSON.parse(cleaned);}catch{throw new Error('LLM이 올바른 JSON을 반환하지 않았습니다. 다시 분류해주세요.');}
  }
  function domainId(label){
    const upper=label.toUpperCase().replace(/[^A-Z0-9_]/g,'_').replace(/^_+|_+$/g,'');
    if(/^[A-Z][A-Z0-9_]{0,39}$/.test(upper))return upper;
    // Korean labels remain visible names; the hash is only a stable graph key.
    let hash=2166136261;for(const char of label)hash=Math.imul(hash^char.codePointAt(0),16777619)>>>0;
    return 'TOPIC_'+hash.toString(16).toUpperCase().padStart(8,'0');
  }
  function validate(state,item){
    if(!item||typeof item.l1!=='string'||typeof item.l2!=='string')throw new Error('분류 결과에는 l1과 l2가 필요합니다.');
    const l1=item.l1.trim(),l2=item.l2.trim();
    if(!l1||!l2||l1.length>80||l2.length>120||G.norm(l1)===G.norm(l2))throw new Error('L1/L2 이름이 올바르지 않습니다.');
    if(G.norm(l1)==='feeling')throw new Error('feeling L1은 사용하지 않습니다. 직접 드러난 대상의 주제로 다시 분류해주세요.');
    const existing=state.domains.find(d=>G.norm(d.id)===G.norm(l1)||G.norm(d.label)===G.norm(l1)||d.fields.some(f=>G.norm(f)===G.norm(l1)));
    const id=existing?.id||domainId(l1);
    const newDomains=existing?[]:[{id,label:l1,source:'semantic',fields:[]}];
    const known=G.resolve(state,l2,id);
    return {newDomains,memory:{l1:id,l2:known?.name||l2}};
  }
  const mergeSchema={type:'object',additionalProperties:false,required:['pairs'],properties:{pairs:{type:'array',maxItems:12,items:{type:'object',additionalProperties:false,required:['fromId','toId','reason'],properties:{fromId:{type:'string'},toId:{type:'string'},reason:{type:'string'}}}}}};
  function mergeMessages(state){
    const topics=state.topics.filter(t=>!t.mergedInto);
    if(topics.length>150)throw new Error('한 번에 병합 후보를 찾을 수 있는 Topic은 150개까지입니다.');
    const context=topics.map(t=>({id:t.id,name:t.name,parent:t.parent,aliases:t.aliases,examples:state.links.filter(l=>l.topicId===t.id).slice(0,2).map(l=>state.claims.find(c=>c.id===l.claimId)?.expression).filter(Boolean)}));
    return [{role:'system',content:'기억 그래프의 동일 개념 중복 L2 Topic만 찾는다. 같은 L1 안에서 의미가 완전히 동일한 별칭 또는 표기 변형만 병합 후보로 제안한다. 상위·하위 개념, 일부 단어가 겹치는 개념, 관련되지만 별개의 장소·음식·사람, 다른 평가만 공유하는 개념은 병합하지 않는다. 불확실하면 pairs=[]로 반환한다. 기존 ID만 사용하고 각 이유를 짧게 설명한다. JSON만 반환한다.'},{role:'user',content:JSON.stringify({topics:context,schema:mergeSchema})}];
  }
  function validateMerge(state, raw){
    if(!raw || !Array.isArray(raw.pairs) || raw.pairs.length>12)throw new Error('병합 후보 응답 형식이 올바르지 않습니다.');
    return raw.pairs.flatMap(p=>{
      if(!p || typeof p.reason!=='string'||p.reason.length>1000)return [];
      const a=G.canonical(state,p.fromId),b=G.canonical(state,p.toId);
      if(!a||!b||a.id===b.id||a.parent!==b.parent)return [];
      const ca=G.catalog.find(c=>G.norm(c[1])===G.norm(a.name)),cb=G.catalog.find(c=>G.norm(c[1])===G.norm(b.name));
      if(ca&&cb&&ca[1]!==cb[1])return [];
      return [{fromId:a.id,toId:b.id,reason:p.reason}];
    });
  }
  const api={schema,messages,parse,validate,mergeSchema,mergeMessages,validateMerge};
  if(typeof module!=='undefined'&&module.exports)module.exports=api;
  root.MemoryGraphLLM=api;
})(typeof globalThis!=='undefined'?globalThis:this);
