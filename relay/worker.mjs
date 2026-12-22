// Cloudflare module worker. Configure BOT_TOKEN as a Secret, never in the code.
// No routes to the Android LAN, no webhook, cookies, database or request logging.
const methods = new Set(['/sendMessage','/getUpdates','/deleteMessage','/answerCallbackQuery']);
const headers = {'Content-Type':'application/json','Cache-Control':'no-store'};
const error = status => new Response('{"ok":false}',{status,headers});
const digest = value => crypto.subtle.digest('SHA-256',new TextEncoder().encode(value));

const configured = env => /^[0-9]{5,15}:[A-Za-z0-9_-]{30,80}$/.test(env.BOT_TOKEN || '');
const base = env => 'https://api.telegram.org/bot'+env.BOT_TOKEN;
let lastCheck;
async function check(env) {
  if (!configured(env)) return 'TOKEN_MISSING_OR_FORMAT — مقدار BOT_TOKEN را در Secrets بررسی کن.';
  try {
    for (const method of ['getMe','getWebhookInfo']) {
      const r = await fetch(base(env)+'/'+method,{method:'POST',redirect:'manual',signal:AbortSignal.timeout(6000)});
      if (r.status===401 || r.status===404) return 'TOKEN_REJECTED — تلگرام توکن را نپذیرفت.';
      if (r.status===429) return 'RATE_LIMITED — کمی بعد دوباره امتحان کن.';
      if (!r.ok) return 'TELEGRAM_ERROR — پاسخ ناموفق از تلگرام.';
      const data = await r.json();
      if (!data.ok || !data.result) return 'INVALID_RESPONSE — پاسخ تلگرام معتبر نبود.';
      if (method==='getMe' && !data.result.is_bot) return 'INVALID_RESPONSE';
      if (method==='getWebhookInfo' && data.result.url) return 'WEBHOOK_ACTIVE — وب‌هوک فعال است و با دریافت پیام در اندروید تداخل دارد.';
    }
    return 'BOT_OK — توکن معتبر و وب‌هوک خاموش است. برای تست مسیر اندروید، اشتراک را روشن کن و در چت خصوصی ربات /start بفرست.';
  } catch { return 'NETWORK_ERROR — ارتباط Worker با تلگرام کامل نشد.'; }
}
function health(env) {
  // Share a brief health result per isolate. Never return bot, chat or webhook identifiers.
  if (!lastCheck || lastCheck.until<Date.now()) lastCheck={until:Date.now()+20000,value:check(env)};
  return lastCheck.value.then(text=>new Response(text,{headers:{
    'Content-Type':'text/plain; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'
  }}));
}
async function greet(env,updates) {
  const seen = new Set();
  for (const update of updates) {
    const m=update.message;
    if (m?.text!=='/start' || m.chat?.type!=='private' || !Number.isSafeInteger(m.chat.id) ||
        m.chat.id<=0 || m.from?.id!==m.chat.id || m.from.is_bot || seen.has(m.chat.id) ||
        !Number.isInteger(m.date) || Math.abs(Date.now()/1000-m.date)>120) continue;
    seen.add(m.chat.id);
    try {
      const reply=await fetch(base(env)+'/sendMessage',{
        method:'POST',redirect:'manual',signal:AbortSignal.timeout(5000),
        headers:{'Content-Type':'application/json'},
        body:JSON.stringify({chat_id:m.chat.id,text:'✅ ربات پاسخ می‌دهد. این فقط آزمایش اتصال است و دسترسی پیامک نمی‌دهد.'})
      });
      await reply.body?.cancel();
    } catch { /* A diagnostic reply must not interrupt the Android update stream. */ }
  }
}

export default {
  async fetch(request,env,ctx) {
    const {pathname,search,protocol} = new URL(request.url);
    if (protocol==='https:' && request.method==='GET' && !search && (pathname==='/' || pathname==='/health'))
      return health(env);
    if (protocol !== 'https:' || request.method !== 'POST' || search || !methods.has(pathname)) return error(404);
    if (!configured(env)) return error(503);
    const auth = request.headers.get('Authorization') || '';
    if (auth.length>110 || !crypto.subtle.timingSafeEqual(await digest(auth),await digest('Bearer '+env.BOT_TOKEN)))
      return error(403);
    if (request.headers.get('content-type')?.split(';')[0] !== 'application/json') return error(415);
    // Persian and emoji can require multiple bytes per character.
    const limit=pathname==='/sendMessage'?24576:8192;
    if (Number(request.headers.get('content-length'))>limit) return error(413);
    try {
      const reader=request.body?.getReader();
      if (!reader) return error(400);
      const body=new Uint8Array(limit);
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
      if (pathname==='/getUpdates') {
        // Observe the existing authorized poll. Never compete for or acknowledge Android updates.
        const raw=await response.text();
        const data=JSON.parse(raw);
        if (data.ok && Array.isArray(data.result) && data.result.length) {
          const task=greet(env,data.result);
          if (ctx?.waitUntil) ctx.waitUntil(task);
          else await task;
        }
        return new Response(raw,{headers});
      }
      return new Response(response.body,{headers});
    } catch { return error(502); }
  }
};
