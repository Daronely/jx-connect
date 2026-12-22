const {Miniflare,Response}=require('miniflare');
const assert=require('node:assert/strict');
(async()=>{
 const token='123456:'+ 'T'.repeat(35);
 let seen=0;
 const mf=new Miniflare({modules:true,scriptPath:'relay/worker.mjs',compatibilityDate:'2025-01-01',bindings:{BOT_TOKEN:token},
 outboundService:async request=>{
  seen++;
  assert.equal(request.url,'https://api.telegram.org/bot'+token+'/sendMessage');
  assert.equal(request.headers.get('authorization'),null);
  return new Response('{"ok":true,"result":{"message_id":21}}');
 }});
 try {
  for (const auth of ['wrong',token]) {
   const r=await mf.dispatchFetch('https://worker.invalid/sendMessage',{method:'POST',headers:{Authorization:'Bearer '+auth,'Content-Type':'application/json'},body:'{"text":"fixture"}'});
   assert.equal(r.status,auth==='wrong'?403:200);
  }
  assert.equal(seen,1);
  console.log('Local workerd accepted authenticated mock request and rejected invalid bearer');
 } finally {await mf.dispose()}
})().catch(e=>{console.error(e.message.slice(0,120));process.exitCode=1});
