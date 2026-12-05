(function(root){
  'use strict';
  const fields=new Set(['TIME','LOCATION','MEDIA','PHOTO','WALK','ROUTE','WEATHER','VISUAL_THEME','COLOR_FIND']);
  const sentiments=new Set(['positive','negative','neutral']);
  const profiles=new Set(['current','preference','none']);
  const schema={type:'object',additionalProperties:false,required:['memories'],properties:{memories:{type:'array',minItems:0,maxItems:12,items:{type:'object',additionalProperties:false,required:['expression','reason','topic','historyFields','sentiment','profile_type'],properties:{expression:{type:'string'},reason:{type:'string'},topic:{type:'string'},historyFields:{type:'array',items:{type:'string',enum:[...fields]}},sentiment:{type:'string',enum:[...sentiments]},profile_type:{type:'string',enum:[...profiles]}}}}}};
  const clean=(value,max)=>String(value).replaceAll('<|','＜|').replace(/[\r\n]+/g,' ').trim().slice(0,max);
  function messages(promptTemplate,systemPrompt,text){
    if(typeof promptTemplate!=='string'||!promptTemplate.includes('{{USER_MESSAGE}}')||!promptTemplate.includes('{{HISTORY_CONTEXT}}'))throw Error('앱 atomic memory 프롬프트를 불러오지 못했습니다.');
    const prompt=promptTemplate.replace(/\{\{USER_MESSAGE\}\}|\{\{HISTORY_CONTEXT\}\}/g,token=>
      token==='{{USER_MESSAGE}}'?clean(text,600):'연결된 History 없음');
    return [{role:'system',content:systemPrompt},{role:'user',content:prompt}];
  }
  function parse(text){
    if(typeof text!=='string')throw Error('Atomic memory 추출 응답이 비어 있습니다.');
    const withoutFence=text.replace(/```json\s*/gi,'').replace(/```/g,'').trim(),start=withoutFence.indexOf('{'),end=withoutFence.lastIndexOf('}');
    if(start<0||end<=start)throw Error('Atomic memory 추출 JSON이 없습니다.');
    try{return JSON.parse(withoutFence.slice(start,end+1));}catch{throw Error('Atomic memory 추출 JSON이 올바르지 않습니다.');}
  }
  function validate(raw){
    if(!raw||!Array.isArray(raw.memories)||raw.memories.length>12)throw Error('Atomic memory 응답에는 0~12개의 memories 배열이 필요합니다.');
    return raw.memories.flatMap(item=>{
      if(!item||typeof item.expression!=='string'||typeof item.reason!=='string'||typeof item.topic!=='string')return [];
      const expression=item.expression.trim(),reason=item.reason.trim(),topic=item.topic.trim();
      if(!expression||!reason||!topic)return [];
      const historyFields=[...new Set((Array.isArray(item.historyFields)?item.historyFields:[]).filter(field=>fields.has(field)))];
      return [{expression:expression.slice(0,300),reason:reason.slice(0,300),topic:topic.slice(0,120),historyFields,sentiment:sentiments.has(item.sentiment)?item.sentiment:'neutral',profile_type:profiles.has(item.profile_type)?item.profile_type:'none'}];
    });
  }
  const api={schema,messages,parse,validate};
  if(typeof module!=='undefined'&&module.exports)module.exports=api;
  root.MemoryAtomicExtraction=api;
})(typeof globalThis!=='undefined'?globalThis:this);
