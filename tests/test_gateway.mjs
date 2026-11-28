import assert from 'node:assert/strict';
import worker from '../cloudflare-worker/index.js';
let calls=0;
const saved=globalThis.fetch;
globalThis.fetch=async (url, options)=>{
  calls++;
  assert.equal(url,'https://api.deepseek.com/chat/completions');
  const req=JSON.parse(options.body);
  assert.equal(req.model,'deepseek-flash');
  assert.equal(req.messages[1].content.includes('XTAGFK120'),false);
  return new Response(JSON.stringify({choices:[{message:{content:'Двигатель пока холодный.'}}]}),{status:200});
};
const env={DEEPSEEK_API_KEY:'test-key',VESTA_CLIENT_TOKEN:'a-very-long-private-test-token'};
const req=(token,q='Как двигатель?',car={rpm:800,coolant_c:50,fresh:true})=>new Request('https://example.workers.dev/ask',{method:'POST',headers:{'authorization':'Bearer '+token,'content-type':'application/json'},body:JSON.stringify({question:q,vehicle:car})});
try {
  let r=await worker.fetch(req('wrong-token'),env);assert.equal(r.status,401);assert.equal(calls,0);
  r=await worker.fetch(req(env.VESTA_CLIENT_TOKEN),env);assert.equal(r.status,200);assert.equal((await r.json()).answer,'Двигатель пока холодный.');assert.equal(calls,1);
  r=await worker.fetch(req(env.VESTA_CLIENT_TOKEN,'x'.repeat(1201)),env);assert.equal(r.status,400);assert.equal(calls,1);
  r=await worker.fetch(new Request('https://example.workers.dev/ask'),env);assert.equal(r.status,404);
  console.log('PASS 4 gateway checks');
} finally {globalThis.fetch=saved;}
