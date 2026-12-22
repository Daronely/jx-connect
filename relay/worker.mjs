// Cloudflare module worker. Configure BOT_TOKEN as a Secret, never in the code.
// No routes to the Android LAN, no webhook, cookies, database or request logging.
const methods = new Set(['/sendMessage','/getUpdates','/deleteMessage','/answerCallbackQuery']);
const headers = {'Content-Type':'application/json','Cache-Control':'no-store'};
const error = status => new Response('{"ok":false}',{status,headers});
const digest = value => crypto.subtle.digest('SHA-256',new TextEncoder().encode(value));

export default {
  async fetch(request,env) {
    const {pathname,search,protocol} = new URL(request.url);
    if (protocol !== 'https:' || request.method !== 'POST' || search || !methods.has(pathname)) return error(404);
    if (!env.BOT_TOKEN || !/^[0-9]{5,15}:[A-Za-z0-9_-]{30,80}$/.test(env.BOT_TOKEN)) return error(503);
    const auth = request.headers.get('Authorization') || '';
    if (auth.length>110 || !crypto.subtle.timingSafeEqual(await digest(auth),await digest('Bearer '+env.BOT_TOKEN)))
      return error(403);
    if (request.headers.get('content-type')?.split(';')[0] !== 'application/json') return error(415);
    if (Number(request.headers.get('content-length'))>8192) return error(413);
    try {
      const reader=request.body?.getReader();
      if (!reader) return error(400);
      const body=new Uint8Array(8192);
      let length=0;
      for (;;) {
        const {done,value}=await reader.read();
        if (done) break;
        if (length+value.length>body.length) { await reader.cancel(); return error(413); }
        body.set(value,length);
        length+=value.length;
      }
      const payload=JSON.parse(new TextDecoder().decode(body.subarray(0,length)));
      const response=await fetch('https://api.telegram.org/bot'+env.BOT_TOKEN+pathname,{
        method:'POST',headers:{'Content-Type':'application/json'},redirect:'manual',
        body:JSON.stringify(payload)
      });
      if (!response.ok) return error(response.status>=400?response.status:502);
      return new Response(response.body,{headers});
    } catch { return error(502); }
  }
};
