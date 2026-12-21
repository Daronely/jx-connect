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
    $('error').textContent = 'دوربین در دسترس نیست. اجازهٔ دوربین را بررسی کن یا لینک خصوصی را وارد کن.';
  }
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
  rows = [];
  initialized = false;
  thread = null;
  $('query').value = '';
  $('notice').hidden = $('retry').hidden = true;
  render();
  show('pair');
  $('error').textContent = reason;
}
$('disconnect').onclick = () => reset();
$('retry').onclick = () => refresh();
function element(tag, value, cls) {
  const node = document.createElement(tag);
  node.textContent = value;
  node.dir = 'auto';
  if (cls) node.className = cls;
  return node;
}
function render() {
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
  try {
    const r = await fetch(session.url,{headers:{Authorization:'Bearer '+session.key},cache:'no-store',
      credentials:'omit',redirect:'error',referrerPolicy:'no-referrer',signal:current.signal});
    if (current !== request || !session) return;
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
    const changed = !initialized || JSON.stringify(rows)!==JSON.stringify(next);
    rows = next;
    initialized = true;
    if (changed) render();
    $('status').textContent = 'متصل به اندروید';
    $('retry').hidden = true;
  } catch {
    if (current !== request || !session) return;
    $('status').textContent = 'اتصال برقرار نشد';
    $('retry').hidden = false;
    $('messages').textContent = 'وای‌فای، گواهی و فعال بودن اشتراک اندروید را بررسی کن.';
    initialized = false;
    rows = [];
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
