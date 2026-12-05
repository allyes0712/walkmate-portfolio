// Read-only source snapshot -> LLM-projected graph. Run after serve.py.
const fs=require('node:fs');
const path=require('node:path');
const G=require('./graph-core.js');
const L=require('./llm.js');
(async()=>{
  const state=G.empty(), audit=[];
  const rows=JSON.parse(fs.readFileSync(path.join(__dirname,'atomic-claims.snapshot.json'),'utf8'));
  for(const row of rows){
    const claim=G.normalizeClaim({...row,origin:'sample'});
    const prompt=fs.readFileSync(path.join(__dirname,'prompt.md'),'utf8');
    const messages=L.messages(state,claim,prompt);
    let proposal,result;
    for(let attempt=0;attempt<3;attempt++){
      const response=await fetch('http://127.0.0.1:8876/llm/chat',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({backend:'ollama',port:11434,model:'gemma4:e2b',messages,schema:L.schema})});
      result=await response.json();if(!response.ok)throw Error(result.error);
      try{proposal=L.validate(state,L.parse(result.content));break;}
      catch(e){if(attempt===2)throw e;console.log('Validation retry:',e.message);messages.push({role:'assistant',content:result.content},{role:'user',content:'검증 오류: '+e.message+' JSON 객체 하나를 수정하여 반환하세요.'});}
    }
    state.domains.push(...proposal.newDomains);
    G.addClaim(state,claim,[{name:proposal.memory.l2,parent:proposal.memory.l1,method:'기존 atomic memory · Gemma 주제 분류'}]);
    audit.push({claimId:claim.id,model:result.model,at:new Date().toISOString(),proposal});
    console.log(JSON.stringify({claim:claim.expression,proposal}));
  }
  G.validate(state);
  const bootstrap={workspaceId:'walkmate-public-sample',source:'합성 예시 · Gemma 4 E2B 분류',model:'gemma4:e2b',state,audit};
  fs.writeFileSync(path.join(__dirname,'seed.json'),JSON.stringify(bootstrap,null,2));
})().catch(e=>{console.error(e.message);process.exitCode=1;});
