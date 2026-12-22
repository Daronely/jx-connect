import assert from 'node:assert/strict';
import {timingSafeEqual,webcrypto} from 'node:crypto';
import worker from '../../relay/worker.mjs';
Object.defineProperty(globalThis,'crypto',{value:webcrypto,configurable:true});
crypto.subtle.timingSafeEqual=timingSafeEqual;
const env={BOT_TOKEN:'123456:'+ 'x'.repeat(35)};
let calls=0;
globalThis.fetch=async (url,options)=>{
  calls++;
  assert.equal(url,'https://api.telegram.org/bot'+env.BOT_TOKEN+'/getUpdates');
  assert.equal(options.redirect,'manual');
  return Response.json({ok:true,result:[]});
};
async function run(path,token,body='{}') {
  const request = new Request('https://worker.invalid/'+path,{method:'POST',
    headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body});
  return (await worker.fetch(request,env)).status;
}
assert.equal(await run('getUpdates','wrong'),403);
assert.equal(await run('getUpdates?url=x',env.BOT_TOKEN),404);
assert.equal(await run('sendPhoto',env.BOT_TOKEN),404);
assert.equal(await run('getUpdates',env.BOT_TOKEN,' '.repeat(8193)),413);
assert.equal(await run('getUpdates',env.BOT_TOKEN),200);
assert.equal(calls,1);
globalThis.fetch=async (url,options)=>{
  assert.equal(url,'https://api.telegram.org/bot'+env.BOT_TOKEN+'/sendMessage');
  assert.equal(JSON.parse(options.body).text,'文'.repeat(3500));
  return Response.json({ok:true,result:{}});
};
assert.equal(await run('sendMessage',env.BOT_TOKEN,JSON.stringify({text:'文'.repeat(3500)})),200);
assert.equal(await run('sendMessage',env.BOT_TOKEN,' '.repeat(24577)),413);
console.log('Relay auth, size, method and destination checks passed with a mocked Telegram endpoint');
for(const [kind,status] of [['no-token','TOKEN_MISSING_OR_FORMAT'],['invalid','TOKEN_REJECTED'],['hook','WEBHOOK_ACTIVE'],['offline','NETWORK_ERROR']]){
  const probe=(await import('../../relay/worker.mjs?'+kind)).default;
  globalThis.fetch=async url=>{
    if(kind==='offline') throw Error();
    if(kind==='invalid') return new Response('',{status:401});
    return Response.json({ok:true,result:url.endsWith('/getMe')?{is_bot:true}:{url:'sensitive_fixture'}});
  };
  const response=await probe.fetch(new Request('https://worker.invalid/health'),kind==='no-token'?{}:env);
  const result=await response.text();
  assert(result.startsWith(status));
  assert(!result.includes('sensitive_fixture'));
}
console.log('Health failure cases passed');
