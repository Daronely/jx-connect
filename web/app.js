'use strict';
const $ = id => document.getElementById(id);
const video = document.querySelector('video');
const installed = navigator.standalone || matchMedia('(display-mode: standalone)').matches;
const show = id => {
  for (const screen of ['install','pair','inbox']) $(screen).hidden = screen !== id;
};
show(installed ? 'pair' : 'install');
$('continue').onclick = () => show('pair');
if ('serviceWorker' in navigator) navigator.serviceWorker.register('./sw.js').catch(() => {});

let session, timer, request, thread = null, rows = [], initialized = false;
let stream, scanId = 0, bannerTimer;
function parseLink(raw) {
  raw = raw.trim().replace(/^https:\/\/jx3\.ir\/connect\/#/, '');
  const match = raw.trim().match(/^https:\/\/((?:10|192\.168|172\.(?:1[6-9]|2\d|3[01]))\.[\d.]+):(\d{1,5})\/#([\w-]{43})$/);
  if (!match || !Number(match[2]) || Number(match[2]) > 65535) return null;
  const octets = match[1].split('.');
  if (octets.length !== 4 || octets.some(n => !n || Number(n)>255 || String(Number(n))!==n)) return null;
  return {url:'https://' + match[1] + ':' + match[2] + '/inbox', key:match[3]};
}
function stopCamera() {
  scanId++;
  if (stream) stream.getTracks().forEach(track => track.stop());
  video.srcObject = null;
  $('camera').hidden = true;
  $('scan').hidden = false;
}
$('cancel').onclick = stopCamera;
$('scan').onclick = async () => {
  const id = ++scanId;
  if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
    $('error').textContent = 'دوربین زنده در این مرورگر در دسترس نیست. از دکمهٔ عکس QR استفاده کن.';
    return;
  }
  $('error').textContent = '';
  $('scan').hidden = true;
  $('camera').hidden = false;
  try {
    const media = await navigator.mediaDevices.getUserMedia({video:{facingMode:{ideal:'environment'}},audio:false});
    if (scanId !== id) return media.getTracks().forEach(t => t.stop());
    stream = media;
    video.srcObject = stream;
    await video.play();
    const canvas = document.createElement('canvas');
    const ctx = canvas.getContext('2d',{willReadFrequently:true});
    canvas.width = canvas.height = 480;
    function frame() {
      if (scanId !== id) return;
      const w = video.videoWidth, h = video.videoHeight, size = Math.min(w,h);
      if (size) {
        ctx.drawImage(video,(w-size)/2,(h-size)/2,size,size,0,0,480,480);
        const result = jsQR(ctx.getImageData(0,0,480,480).data,480,480,{inversionAttempts:'dontInvert'});
        if (result) return connect(result.data);
      }
      setTimeout(frame,200);
    }
    frame();
  } catch {
    if (scanId !== id) return;
    stopCamera();
    $('error').textContent = 'در تنظیمات آیفون، Safari ← Camera را روی Ask بگذار یا با دوربین خود آیفون کد دوم را باز کن.';
  }
};
$('photo').onclick = () => {
  stopCamera();
  $('imageFile').click();
};
$('imageFile').onchange = async event => {
  const file = event.target.files[0];
  event.target.value = '';
  if (!file) return;
  const url = URL.createObjectURL(file);
  try {
    const img = new Image();
    img.src = url;
    await img.decode();
    const scale = Math.min(1,1400 / Math.max(img.width,img.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(img.width * scale);
    canvas.height = Math.round(img.height * scale);
    const ctx = canvas.getContext('2d');
    ctx.drawImage(img,0,0,canvas.width,canvas.height);
    const result = jsQR(ctx.getImageData(0,0,canvas.width,canvas.height).data,canvas.width,canvas.height);
    if (!result) throw Error();
    connect(result.data);
  } catch {
    $('error').textContent = 'کد خوانده نشد. یک عکس واضح از QR دوم بگیر.';
  } finally { URL.revokeObjectURL(url); }
};
$('join').onclick = () => connect($('address').value);
function connect(raw) {
  stopCamera();
  $('address').value = '';
  const next = parseLink(raw);
  if (!next) {
    $('error').textContent = 'کد صندوق معتبر نیست. QR دوم اندروید را اسکن کن.';
    return;
  }
  $('error').textContent = '';
  session = next;
  show('inbox');
  $('status').textContent = 'در حال اتصال…';
  refresh();
}
function reset(reason = '') {
  clearTimeout(timer);
  session = null;
  if (request) request.abort();
  replyMode = null;
  composing = null;
  $('draft').value = $('feedback').textContent = '';
  rows = [];
  initialized = false;
  thread = null;
  $('query').value = '';
  $('notice').hidden = $('diagnostics').hidden = true;
  render();
  show('pair');
  $('error').textContent = reason;
}
$('disconnect').onclick = () => reset();
$('retry').onclick = () => refresh();
$('direct').onclick = () => {
  if (!session) return;
  const local = new URL('/', session.url);
  local.hash = session.key;
  location.assign(local.href);
};
function element(tag, value, cls) {
  const node = document.createElement(tag);
  node.textContent = value;
  node.dir = 'auto';
  if (cls) node.className = cls;
  return node;
}
let replyMode = null, composing = null, sending = false;
function updateComposer() {
  $('composer').hidden = thread === null || !initialized;
  if (composing !== thread) {
    composing = thread;
    $('draft').value = $('feedback').textContent = '';
  }
  const eligible = /^[+]?[0-9]{8,15}$/.test(thread || '') && rows.some(r => r.sender === thread);
  $('controls').hidden = !eligible || replyMode !== 'enabled';
  $('guide').textContent = !eligible ? 'پاسخ فقط برای شماره‌های تلفن موجود در صندوق فعال است.' :
    replyMode === 'enabled' ? '' : replyMode === 'disabled' ?
      'در اندروید، زیر کد دوم «اجازهٔ پاسخ از آیفون» را بزن.' : 'برای پاسخ، نسخهٔ ۰٫۳ اندروید را نصب کن.';
}
$('send').onclick = async () => {
  const row = rows.find(r => r.sender === thread);
  const text = $('draft').value.trim();
  if (!text) { $('feedback').textContent = 'متن پاسخ را بنویس.'; return; }
  if (sending || !session || !row || replyMode !== 'enabled') return;
  if (!confirm('ارسال پیامک از سیم‌کارت اندروید به ' + row.sender + '؟ هزینهٔ پیامک اعمال می‌شود.')) return;
  const active = session;
  const nonce = Array.from(crypto.getRandomValues(new Uint8Array(16)),b => b.toString(16).padStart(2,'0')).join('');
  sending = $('send').disabled = $('draft').disabled = true;
  $('feedback').textContent = 'در حال ارسال درخواست…';
  const abort = new AbortController();
  const timeout = setTimeout(() => abort.abort(),12000);
  try {
    const response = await fetch(active.url.replace('/inbox','/reply'),{
      method:'POST',credentials:'omit',cache:'no-store',redirect:'error',signal:abort.signal,
      headers:{Authorization:'Bearer '+active.key,'Content-Type':'text/plain;charset=UTF-8'},
      body:JSON.stringify({id:row.id,sender:row.sender,text,nonce})
    });
    if (!response.ok) throw Error();
    const result = await response.json();
    if (session !== active || thread !== row.sender) return;
    if (result.status === 'submitted') {
      $('draft').value = '';
      $('feedback').textContent = 'درخواست به برنامهٔ پیامک اندروید سپرده شد. تحویل هنوز تأیید نشده.';
    } else {
      $('feedback').textContent = ({disabled:'اجازهٔ پاسخ را روی اندروید فعال کن.',limited:'چند ثانیه صبر کن.',duplicate:'درخواست تکراری بود.'})[result.status] || 'ارسال پذیرفته نشد. شماره و سیم‌کارت را بررسی کن.';
    }
  } catch {
    if (session === active && thread === row.sender) $('feedback').textContent = 'نتیجه نامشخص است. پیش از تلاش دوباره پیام‌های ارسالی اندروید را بررسی کن.';
  } finally {
    clearTimeout(timeout);
    sending = $('send').disabled = $('draft').disabled = false;
  }
};
function render() {
  updateComposer();
  const list = $('messages');
  list.textContent = '';
  $('back').hidden = thread === null;
  $('filter').hidden = thread !== null;
  $('heading').textContent = thread === null ? 'پیام‌ها' : thread || 'ناشناس';
  const seen = new Set();
  const term = $('query').value.trim().toLowerCase();
  for (const row of rows) {
    const date = new Date(row.date);
    const time = element('time',date.toLocaleString('fa-IR',{month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'}));
    if (thread !== null) {
      if (thread !== row.sender) continue;
      const item = document.createElement('article');
      item.append(element('p',row.body),time);
      list.append(item);
      continue;
    }
    if (seen.has(row.sender) || !(row.sender+' '+row.body).toLowerCase().includes(term)) continue;
    seen.add(row.sender);
    const name = row.sender || 'ناشناس';
    const button = document.createElement('button');
    button.className = 'row';
    const preview = document.createElement('div');
    preview.className = 'preview';
    preview.append(element('b',name), time, element('span',row.body));
    button.append(element('b',name.slice(0,1),'avatar'),preview);
    button.onclick = () => { thread = row.sender; render(); window.scrollTo(0,0); };
    list.append(button);
  }
  if (initialized && !list.children.length) list.append(element('p',term?'پیامی پیدا نشد.':'پیامی برای نمایش نیست.'));
}
$('query').oninput = render;
$('back').onclick = () => {thread = null; render();};
async function refresh() {
  clearTimeout(timer);
  if (!session || document.hidden) return;
  if (request) request.abort();
  const current = new AbortController();
  request = current;
  const timeout = setTimeout(() => current.abort(),9000);
  let responseStatus = 0;
  try {
    const r = await fetch(session.url,{headers:{Authorization:'Bearer '+session.key},cache:'no-store',
      credentials:'omit',redirect:'error',referrerPolicy:'no-referrer',signal:current.signal});
    if (current !== request || !session) return;
    responseStatus = r.status;
    if (r.status === 403) return reset('دسترسی پایان یافته. دوباره QR صندوق را اسکن کن.');
    if (!r.ok) throw Error();
    const next = await r.json();
    if (current !== request || !session) return;
    if (!Array.isArray(next) || next.some(item => typeof item.body !== 'string' || typeof item.sender !== 'string' || !item.id)) throw Error();
    if (initialized && next.length && !rows.some(old => old.id === next[0].id)) {
      const sender = next[0].sender;
      $('notice').textContent = 'پیام تازه از ' + (sender || 'ناشناس');
      $('notice').hidden = false;
      $('notice').onclick = () => {thread = sender; $('notice').hidden = true; render(); window.scrollTo(0,0);};
      clearTimeout(bannerTimer);
      bannerTimer = setTimeout(() => $('notice').hidden = true,5000);
    }
    const mode = r.headers.get('X-JX-Reply');
    const changed = mode !== replyMode || !initialized || JSON.stringify(rows)!==JSON.stringify(next);
    replyMode = mode;
    rows = next;
    initialized = true;
    if (changed) render();
    $('status').textContent = 'متصل به اندروید';
    $('diagnostics').hidden = true;
  } catch {
    if (current !== request || !session) return;
    const host = new URL(session.url).hostname;
    $('status').textContent = 'اتصال برقرار نشد';
    $('diagnostics').hidden = false;
    $('direct').hidden = !!responseStatus;
    $('notice').hidden = true;
    $('messages').textContent = responseStatus === 503
      ? 'اندروید در دسترس است ولی خواندن پیامک‌ها ممکن نشد. مجوز SMS برنامه را در تنظیمات اندروید بررسی کن.'
      : responseStatus ? 'پاسخ نامعتبر از اندروید (' + responseStatus + ').'
      : current.signal.aborted
        ? 'اندروید در نشانی ' + host + ' پاسخ نداد. اشتراک را باز نگه دار و اتصال دو گوشی به یک شبکه را بررسی کن.'
        : 'Safari نتوانست به ' + host + ' وصل شود. برای بررسی اتصال و گواهی، صندوق را مستقیم باز کن.';
    initialized = false;
    rows = [];
    updateComposer();
  } finally {
    clearTimeout(timeout);
    if (current === request && session && !document.hidden) timer = setTimeout(refresh,5000);
  }
}
document.addEventListener('visibilitychange',() => {
  if (document.hidden) {stopCamera(); clearTimeout(timer);}
  else refresh();
});
window.addEventListener('pagehide',stopCamera);

function openPairingLink() {
  if (!location.hash) return;
  const link = location.hash.slice(1);
  history.replaceState(null,'',location.pathname);
  reset();
  connect(link);
}
window.addEventListener('hashchange',openPairingLink);
openPairingLink();
