'use strict';
const $ = id => document.getElementById(id);
// A superseded request must never clear the next section's feedback.
const pendingIndicators=new WeakMap();
function localWait(node){
  pendingIndicators.get(node)?.();
  const delay=setTimeout(()=>{
    node.classList.add('waiting');
    node.setAttribute('aria-busy','true');
  },220);
  function done(){
    if(pendingIndicators.get(node)!==done)return;
    clearTimeout(delay);
    node.classList.remove('waiting');
    node.removeAttribute('aria-busy');
    pendingIndicators.delete(node);
  }
  pendingIndicators.set(node,done);
  return done;
}
// Safari can ignore viewport scale limits. The photo viewer implements its
// own zoom using Pointer Events, independently of page magnification.
document.addEventListener('gesturestart', event => event.preventDefault(), {passive:false});
// Single-finger drags belong to the native scroller. Cancel pinch only when
// the second finger arrives, leaving the photo editor's own gestures alone.
document.addEventListener('touchstart',event=>{
  if(event.touches.length>1 && !event.target.closest('.zoomable') && event.cancelable)event.preventDefault();
},{passive:false});
const video = document.querySelector('video');
const desktop=window.__jxDesktop===true || new URLSearchParams(location.search).get('desktop')==='1';
document.documentElement.classList.toggle('desktop',desktop);
$('pcPair').hidden=!desktop;
const installed = desktop || navigator.standalone || matchMedia('(display-mode: standalone)').matches;
const show = id => {
  document.documentElement.classList.toggle('inboxOpen',id==='inbox');
  $('gear').hidden = id === 'inbox';
  for (const screen of ['install','pair','inbox']) $(screen).hidden = screen !== id;
};
// Keep the setup form and the live dashboard out of the first connection paint.
let linkDeadline, booting=true;
function finishLink(){
  clearTimeout(linkDeadline);
  linkDeadline=null;
  $('linking').hidden=true;
  $('inbox').removeAttribute('aria-busy');
  $('inbox').classList.remove('linkFailed');
}
function unavailable(reason){
  clearTimeout(timer);
  request?.abort();
  request=null;
  finishLink();
  $('inbox').classList.add('linkFailed');
  $('gear').hidden=false;
  $('diagnostics').hidden=false;
  $('move').hidden=!remembered;
  $('direct').hidden=!session?.key;
  $('linkReason').textContent=reason;
}
function beginLink(){
  clearTimeout(linkDeadline);
  $('inbox').classList.remove('linkFailed');
  if(!initialized && thread===null)home();
  $('inbox').setAttribute('aria-busy','true');
  $('gear').hidden=$('diagnostics').hidden=true;
  $('linking').hidden=false;
  linkDeadline=setTimeout(()=>unavailable(tr('اشتراک را روی اندروید باز نگه دار و هر دو گوشی را به یک شبکه وصل کن.')),10000);
  refresh();
}
function signalLost(lost){
  $('hub').classList.toggle('linkLost',lost);
  if(lost && initialized)$('live').textContent=tr('اتصال قطع است');
}
window.addEventListener('offline',()=>signalLost(true));
window.addEventListener('online',()=>{if(initialized)refresh();});
$('continue').onclick = () => show('pair');


let session, timer, request, thread = null, rows = [], initialized = false;
let contactsDue=0;
let remembered, failures = 0, contact = null, contacts = [], contactsAllowed = false;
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
    $('error').textContent = tr('دوربین زنده در این مرورگر در دسترس نیست. از دکمهٔ عکس QR استفاده کن.');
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
    $('error').textContent = tr('در تنظیمات آیفون، Safari ← Camera را روی Ask بگذار یا با دوربین خود آیفون کد دوم را باز کن.');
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
    $('error').textContent = tr('کد خوانده نشد. یک عکس واضح از QR دوم بگیر.');
  } finally { URL.revokeObjectURL(url); }
};
$('join').onclick = () => connect($('address').value);
function connect(raw) {
  window.closeBridge?.();
  leaveGallery();
  stopCamera();
  $('address').value = '';
  const next = parseLink(raw);
  if (!next) {
    $('error').textContent = tr('کد صندوق معتبر نیست. QR دوم اندروید را اسکن کن.');
    return;
  }
  $('error').textContent = '';
  remembered = null;
  hideSheet();
  $('hub').classList.remove('ready');
  $('live').textContent=tr('در حال اتصال…');
  session = next;
  show('inbox');
  $('status').textContent = tr('در حال اتصال…');
  beginLink();
}
function reset(reason = '') {
  window.closeBridge?.();
  finishLink();
  resetChat();
  window.resetDevice?.();
  stopCalls();
  clearRings();
  $('hub').classList.remove('ready');
  $('lastSync').textContent = tr('بررسی اتصال');
  $('notice').textContent = '';
  $('notice').onclick = null;
  delete $('library').dataset.permission;
  conversation++;
  clearTimeout(feedbackTimer);
  clearTimeout(timer);
  leaveGallery();
  home();
  session = remembered = null;
  failures = 0;
  $('status').classList.remove('online');
  contact = null;
  hideSheet();
  $('health').textContent = $('approval').textContent = '';
  $('trust').hidden = $('new').hidden = true;
  if (request) request.abort();
  request=null;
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
function canLeave() {
  return !sending && (!$('draft').value || confirm(tr('پیش‌نویس پاک شود؟')));
}
$('disconnect').onclick = () => { if (canLeave()) reset(); };
$('retry').onclick = () => initialized ? refresh() : beginLink();
$('direct').onclick = () => {
  if (!session || !session.key) return;
  const local = new URL('/', session.url);
  local.hash = session.key;
  location.assign(local.href);
};
function glyph(id){
  const ns='http://www.w3.org/2000/svg';
  const svg=document.createElementNS(ns,'svg'),use=document.createElementNS(ns,'use');
  svg.setAttribute('aria-hidden','true');
  use.setAttribute('href','#'+id);
  svg.append(use);
  return svg;
}
function element(tag, value, cls) {
  const node = document.createElement(tag);
  node.textContent = value;
  node.dir = 'auto';
  if (cls) node.className = cls;
  return node;
}
let replyMode = null, composing = null, sending = false, feedbackTimer, conversation = 0;
function recipient() {
  if (thread === null) return null;
  if (contact === thread && contactsAllowed) return {sender:thread,id:'contact'};
  return rows.find(r=>!r.sent && same(r.sender,thread) && /^[+]?\d{8,15}$/.test(r.sender));
}
function updateComposer() {
  $('composer').hidden = thread === null || !initialized;
  if (composing !== thread) {
    composing = thread;
    $('draft').value = $('feedback').textContent = '';
    resizeDraft();
  }
  const eligible = !!recipient();
  $('controls').hidden = !eligible || replyMode !== 'enabled';
  $('guide').textContent = !eligible ? tr('برای ارسال به این شماره، آن را از مخاطبین انتخاب کن.') :
    replyMode === 'enabled' ? tr('با لمس ارسال، هزینهٔ پیامک اعمال می‌شود.') : replyMode === 'disabled' ?
      tr('در تنظیمات اندروید «ارسال پیامک» را فعال کن.') : tr('برای پاسخ، نسخهٔ ۰٫۳ اندروید را نصب کن.');
}
$('send').onclick = async () => {
  const row = recipient();
  const text = $('draft').value.trim();
  if (!text) { $('feedback').textContent = tr('متن پاسخ را بنویس.'); return; }
  if (sending || !session || !session.key || !initialized || !row || replyMode !== 'enabled') return;
  const sim=Number($('sim').value);
  const active = session;
  const revision = conversation;
  clearTimeout(feedbackTimer);
  const nonce = Array.from(crypto.getRandomValues(new Uint8Array(16)),b => b.toString(16).padStart(2,'0')).join('');
  sending = $('send').disabled = true;
  $('draft').readOnly = true;
  $('feedback').textContent = tr('در حال ارسال درخواست…');
  const abort = new AbortController();
  const timeout = setTimeout(() => abort.abort(),12000);
  try {
    const response = await fetch(active.url.replace('/inbox','/reply'),{
      method:'POST',credentials:'omit',cache:'no-store',redirect:'error',signal:abort.signal,
      headers:{Authorization:'Bearer '+active.key,'Content-Type':'text/plain;charset=UTF-8'},
      body:JSON.stringify({id:row.id,sender:row.sender,text,nonce,sim})
    });
    if (!response.ok) throw Error();
    const result = await response.json();
    if (conversation !== revision || !same(thread,row.sender)) return;
    if (result.status === 'submitted') {
      $('draft').value = '';
      resizeDraft();
      $('feedback').textContent = tr('به اندروید سپرده شد · تحویل تأیید نشده');
      feedbackTimer = setTimeout(()=>{ if (revision === conversation) $('feedback').textContent = ''; },3200);
      jump = true;
      $('messages').scrollTop = $('messages').scrollHeight;
      refresh();
    } else {
      $('feedback').textContent = ({disabled:tr('اجازهٔ پاسخ را روی اندروید فعال کن.'),limited:tr('چند ثانیه صبر کن.'),duplicate:tr('درخواست تکراری بود.')})[result.status] || tr('ارسال پذیرفته نشد. شماره و سیم‌کارت را بررسی کن.');
    }
  } catch {
    if (conversation === revision && same(thread,row.sender)) $('feedback').textContent = tr('نتیجه نامشخص است. پیش از تلاش دوباره پیام‌های ارسالی اندروید را بررسی کن.');
  } finally {
    clearTimeout(timeout);
    sending = $('send').disabled = false;
    $('draft').readOnly = false;
  }
};
function ascii(value) {
  return String(value).replace(/[۰-۹٠-٩]/g,d=>String(d.charCodeAt(0)&15));
}
function phoneKey(raw) {
  const clean = ascii(raw).replace(/[ ()\u200e\u200f-]/g,'');
  if (/^(?:\+98|0098)9\d{9}$/.test(clean)) return '0'+clean.slice(-10);
  return /^\+?\d{8,15}$/.test(clean) ? clean : raw;
}
function display(raw) {
  const key = phoneKey(raw);
  if (/^09\d{9}$/.test(key)) return key.slice(0,4)+' '+key.slice(4,7)+' '+key.slice(7);
  return key || tr('ناشناس');
}
function same(a,b) { return a !== null && b !== null && phoneKey(a) === phoneKey(b); }
const photos=new Map(), pendingPhotos=new Set(), photoRequests=new Set();
const portraits=new IntersectionObserver(entries=>{
  for(const e of entries){
    if(e.isIntersecting)pendingPhotos.add(e.target);
    else pendingPhotos.delete(e.target);
  }
  drainPhotos();
});
function drainPhotos(){
  for(const node of pendingPhotos){
    if(photoRequests.size>=3)break;
    pendingPhotos.delete(node);
    portraits.unobserve(node);
    if(node.isConnected&&session?.key&&contactsAllowed)loadPhoto(node);
  }
}
async function loadPhoto(node){
  const c=new AbortController(), peer=session;
  photoRequests.add(c);
  const timer=setTimeout(()=>c.abort(),6000);
  try{
    const blob=await (await media('/portrait?id='+encodeURIComponent(node.dataset.photo),c)).blob();
    if(!node.isConnected||peer!==session||!contactsAllowed||c.signal.aborted)return;
    const img=new Image(),url=URL.createObjectURL(blob);
    img.alt='';
    img.onload=()=>{
      URL.revokeObjectURL(url);
      if(node.isConnected&&peer===session&&contactsAllowed){
        node.classList.remove('silhouette');
        node.replaceChildren(img);
      }
    };
    img.onerror=()=>URL.revokeObjectURL(url);
    img.src=url;
  }catch{}finally{clearTimeout(timer);photoRequests.delete(c);drainPhotos();}
}
function avatar(label,number) {
  const node = element('span','', 'avatar');
  const hash = Array.from(label).reduce((h,c)=>(h*31+c.charCodeAt(0))>>>0,0);
  node.classList.add('tone'+(hash%8));
  const photo=number&&photos.get(phoneKey(number));
  if(photo){node.dataset.photo=photo;portraits.observe(node);}
  node.setAttribute('aria-hidden','true');
  if (/^[+\d\s-]+$/.test(label) || !label) {
    node.classList.add('silhouette');
  } else {
    const parts=label.trim().split(/\s+/).slice(0,2);
    node.textContent=parts.map(part=>Array.from(part)[0]).join('‌').toUpperCase();
    node.dir='auto';
  }
  return node;
}
const names = new Map(), aliases = new Map(), hiddenItems = new Set();
let chosen, hold, startPoint;
$('messages').addEventListener('scroll',()=>startPoint?.release(),{passive:true});
function labelFor(sender) {
  const key = phoneKey(sender);
  return aliases.get(key) || names.get(key) || '';
}
function clearDirectory() {
  window.closeContactBook?.();
  portraits.disconnect();pendingPhotos.clear();photos.clear();
  for(const c of photoRequests)c.abort();
  lookupRequest?.abort();
  lookupRequest = null;
  contacts = [];
  names.clear();
  selectedName = '';
  contact = null;
  contactsAllowed = false;
  closePicker();
  if (!$('actions').hidden) dismiss();
}
function resetChat() {
  clearDirectory();
  aliases.clear();
  hiddenItems.clear();
  $('clearQuery').hidden = true;
  $('inbox').classList.remove('searching');
}
async function aliasKey(device, number) {
  const bytes = new TextEncoder().encode(device+'|'+phoneKey(number));
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256',bytes));
  return 'jx-name-'+btoa(String.fromCharCode(...digest));
}
async function loadAliases(active) {
  if (!active.name) return;
  try {
    if (!localStorage.getItem('jx-has-names')) return;
    const keys = new Set(rows.map(r=>phoneKey(r.sender)));
    await Promise.all([...keys].map(async key=>{
      const id = await aliasKey(active.name,key);
      if (active !== session || aliases.has(key)) return;
      const name = localStorage.getItem(id);
      if (name) aliases.set(key,name);
    }));
    if (active===session && initialized) render();
  } catch {}
}
function previewName(){
  const name=$('nickname').value.trim();
  $('profileName').textContent=name || tr('نام نمایشی');
  $('profileAvatar').replaceChildren(avatar(name || phoneKey(thread),thread));
}
$('nickname').oninput=previewName;
function openActions(row) {
  if (!initialized || thread===null || !$('veil').hidden) return;
  swipe=null;
  chosen=row;
  $('profileFields').hidden=!!row;
  $('hideItem').hidden=!row;
  $('actionTitle').textContent=row?tr('گزینه‌های پیام'):tr('پروفایل');
  $('copyItem').querySelector('span').textContent=row?tr('کپی متن پیام'):tr('کپی شماره');
  $('actionInfo').textContent=row?tr('پیام روی اندروید باقی می‌ماند.'):'';
  if (!row) {
    $('removeContact').hidden=!contactsAllowed||!contacts.some(c=>same(c.number,thread));
    $('profileNumber').textContent=display(thread);
    $('nickname').value=labelFor(thread) || selectedName;
    previewName();
    $('saveName').disabled=!session.name;
  }
  sheet('actions');
}
$('identity').onclick=()=>openActions(null);
$('identity').onkeydown=e=>{
  if (thread!==null && ['Enter',' '].includes(e.key)) { e.preventDefault(); openActions(null); }
};
$('closeAction').onclick=closeMenu;
$('saveName').onclick=async()=>{
  const number=thread, active=session, name=$('nickname').value.trim();
  try {
    const id=await aliasKey(active.name,number);
    if (active!==session || number!==thread || $('actions').hidden) return;
    if (name) {
      localStorage.setItem('jx-has-names','1');
      localStorage.setItem(id,name);
      aliases.set(phoneKey(number),name);
    } else {
      localStorage.removeItem(id);
      aliases.delete(phoneKey(number));
    }
    dismiss();
    render();
  } catch { $('actionInfo').textContent=tr('ذخیرهٔ نام در مرورگر ممکن نشد.'); }
};
$('copyItem').onclick=async()=>{
  try {
    await navigator.clipboard.writeText(chosen?chosen.body:thread);
    $('actionInfo').textContent=tr('کپی شد.');
  } catch { $('actionInfo').textContent=tr('اجازهٔ کپی در مرورگر را بررسی کن.'); }
};
$('hideItem').onclick=()=>{
  if (!chosen) return;
  hiddenItems.add(chosen.id);
  dismiss();
  render();
};
function bindActions(item,row) {
  item.tabIndex=0;
  item.onkeydown=e=>{
    if (e.key==='Enter' || e.key===' ') { e.preventDefault(); openActions(row); }
  };
  function release(){
    if(startPoint?.item!==item)return;
    clearTimeout(hold);
    item.classList.remove('holding');
    startPoint=null;
  }
  item.oncontextmenu=e=>{
    e.preventDefault();
    if(e.pointerType==='touch' && !startPoint)return;
    release();
    openActions(row);
  };
  item.onpointerdown=e=>{
    if (!e.isPrimary || e.button!==0) return;
    startPoint?.release();
    startPoint={item,x:e.clientX,y:e.clientY,release};
    hold=setTimeout(()=>{
      if(!item.isConnected)return release();
      item.classList.add('holding');
      hold=setTimeout(()=>{
        release();
        if(item.isConnected)openActions(row);
      },320);
    },160);
  };
  item.onpointermove=e=>{
    if (startPoint && Math.hypot(e.clientX-startPoint.x,e.clientY-startPoint.y)>9) release();
  };
  item.onpointerup=item.onpointercancel=item.onpointerleave=release;
}
function cancelSearch() {
  $('query').value='';
  $('query').blur();
  $('inbox').classList.remove('searching');
  $('query').oninput();
}
$('query').onfocus=()=>$('inbox').classList.add('searching');
$('query').onkeydown=e=>{if(e.key==='Escape')cancelSearch();};
$('cancelQuery').onclick=cancelSearch;
$('clearQuery').onclick=()=>{ $('query').value=''; $('query').oninput(); $('query').focus(); };
let selectedName = '', returnScroll = 0, jump = false;
function enter(number, name='', fromContacts=false) {
  if (thread === null) returnScroll = $('messages').scrollTop;
  conversation++;
  thread = number;
  selectedName = name;
  contact = fromContacts ? number : null;
  jump = true;
  render();
}
function render() {
  const chat = thread !== null;
  const list = $('messages');
  const top = list.scrollTop;
  const bottom = list.scrollHeight-top-list.clientHeight < 12;
  $('inbox').classList.toggle('conversation',chat);
  updateComposer();
  $('new').hidden = !initialized || chat || !session.name;
  list.textContent = '';
  $('back').hidden = !chat;
  $('filter').hidden = chat;
  $('msgPrefs').hidden=chat;
  $('identity').tabIndex=chat?0:-1;
  if (chat) $('identity').setAttribute('role','button'); else $('identity').removeAttribute('role');
  const title=chat ? labelFor(thread) || selectedName : '';
  $('heading').textContent = chat ? title || display(thread) : tr('پیام‌ها');
  $('portrait').hidden = !chat;
  $('portrait').replaceChildren();
  if (chat) $('portrait').append(avatar(title || phoneKey(thread),thread));
  const seen = new Set();
  const term = ascii($('query').value.trim().toLowerCase());
  let day = '';
  for (const row of chat ? rows.slice().reverse() : rows) {
    if (hiddenItems.has(row.id)) continue;
    const date = new Date(row.date);
    const time = element('time',date.toLocaleTimeString(locale,{hour:'2-digit',minute:'2-digit'}));
    if (chat) {
      if (!same(thread,row.sender)) continue;
      if (day !== date.toDateString()) {
        day = date.toDateString();
        list.append(element('div',date.toLocaleDateString(locale,{weekday:'long',month:'long',day:'numeric'}),'day'));
      }
      const item = document.createElement('article');
      if (row.sent) item.className = 'sent';
      item.append(element('p',row.body),time);
      if(!row.sent && /رمز|ورود|یک.?بار|تأیید|تایید|احراز|کد امنیتی|otp|verification|passcode|login|sign.?in|security code/i.test(row.body)){
        const codes=ascii(row.body).match(/\d+/g)||[];
        if(codes.length===1 && /^\d{4,8}$/.test(codes[0])){
          const copy=element('button',tr('کپی کد'),'localCopy');
          copy.prepend(glyph('copy'));
          copy.onpointerdown=copy.onkeydown=e=>e.stopPropagation();
          copy.onclick=async e=>{
            e.stopPropagation();
            try{await navigator.clipboard.writeText(codes[0]);copy.replaceChildren(glyph('tick'),tr('کپی شد.'));}
            catch{copy.textContent=tr('اجازهٔ کپی در مرورگر را بررسی کن.');}
          };
          item.append(copy);
        }
      }
      bindActions(item,row);
      list.append(item);
      continue;
    }
    const key = phoneKey(row.sender);
    if (seen.has(key) || !ascii([labelFor(row.sender),row.sender,key,display(row.sender),row.body].join(' ').toLowerCase()).includes(term)) continue;
    seen.add(key);
    if (date.toDateString() !== new Date().toDateString()) time.textContent = date.toLocaleDateString(locale,{month:'short',day:'numeric'});
    const button = document.createElement('button');
    button.className = 'row';
    const preview = document.createElement('div');
    preview.className = 'preview';
    preview.append(element('b',labelFor(row.sender)||display(row.sender)),time);
    if ($('showText').checked) preview.append(element('span',row.body));
    button.append(avatar(labelFor(row.sender)||key,row.sender),preview);
    button.onclick = () => enter(row.sender);
    list.append(button);
  }
  if (initialized && !list.children.length) list.append(element('p',chat?tr('هنوز پیامی در تاریخچهٔ اخیر نیست.'):term?tr('پیامی پیدا نشد.'):tr('پیامی برای نمایش نیست.'),'empty'));
  list.scrollTop = chat && (jump || bottom) ? list.scrollHeight : top;
  jump = false;
}
$('query').oninput = () => { $('clearQuery').hidden=!$('query').value; render(); $('messages').scrollTop = 0; };
$('back').onclick = () => {
  if (!canLeave()) return;
  conversation++;
  document.activeElement?.blur();
  thread = contact = null;
  selectedName = '';
  jump = false;
  render();
  $('messages').scrollTop = returnScroll;
  settle();
};
function resizeDraft() {
  const list = $('messages');
  const pinned = list.scrollHeight-list.scrollTop-list.clientHeight < 12;
  const input = $('draft');
  input.style.height = 'auto';
  input.style.height = Math.min(input.scrollHeight,106)+'px';
  $('send').classList.toggle('ready',!!input.value.trim());
  if (pinned) list.scrollTop = list.scrollHeight;
}
$('draft').oninput = () => {
  clearTimeout(feedbackTimer);
  $('feedback').textContent = '';
  resizeDraft();
};
async function refresh() {
  clearTimeout(timer);
  if (!session || document.hidden || $('inbox').classList.contains('linkFailed')) return;
  if (request) request.abort();
  const current = new AbortController();
  request = current;
  const timeout = setTimeout(() => current.abort(),9000);
  let responseStatus = 0;
  const start = performance.now();
  try {
    if (remembered && !session.key) {
      const active = await pairing.resume(remembered,current.signal);
      if (current !== request || !session) return;
      session = active;
    }
    const headers = {Authorization:'Bearer '+session.key};
    if (new URL(session.url).port === '43871') headers['X-JX-History'] = '1';
    const r = await fetch(session.url,{headers,cache:'no-store',
      credentials:'omit',redirect:'error',referrerPolicy:'no-referrer',signal:current.signal});
    if (current !== request || !session) return;
    responseStatus = r.status;
    if (r.status === 403 && !remembered) return reset(tr('دسترسی پایان یافته. دوباره QR صندوق را اسکن کن.'));
    if (!r.ok) throw Error();
    const next = await r.json();
    if (current !== request || !session) return;
    if (!Array.isArray(next) || next.some(item => typeof item.body !== 'string' || typeof item.sender !== 'string' || !item.id)) throw Error();
    if ($('showBanner').checked && initialized && next.length && !next[0].sent && !rows.some(old => old.id === next[0].id)) {
      const sender = next[0].sender;
      $('notice').textContent = tr('پیام تازه از ') + (sender || tr('ناشناس'));
      $('notice').hidden = false;
      $('notice').onclick = () => {if (!canLeave()) return; leaveGallery(); hideSheet(); messagesApp(); $('notice').hidden = true; enter(sender);};
      clearTimeout(bannerTimer);
      bannerTimer = setTimeout(() => $('notice').hidden = true,5000);
    }
    const simList=r.headers.get('X-JX-Sims')||'';
    const selector=$('sim');
    if(selector.dataset.list!==simList){
      selector.dataset.list=simList;
      selector.replaceChildren(new Option(tr('انتخاب اندروید'),'-1'));
      for(const token of simList.split(',')){
        if(!/^\d+:\d+$/.test(token)) continue;
        const [id,slot]=token.split(':');
        selector.add(new Option(tr('سیم‌کارت ')+slot,id));
      }
      $('simWrap').hidden=selector.length<2;
      $('simName').textContent=selector.selectedOptions[0].textContent;
      if(!$('simPanel').hidden)hideSheet();
    }
    const available=r.headers.get('X-JX-Gallery');
    if(available!==$('library').dataset.permission && available){
      $('library').dataset.permission=available;
      if(!$('library').hidden) gallery();
    }
    const mode = r.headers.get('X-JX-Reply');
    const localName = r.headers.get('X-JX-Local');
    const allowed = r.headers.get('X-JX-Contacts') === 'enabled';
    const needNames=allowed && !contactsAllowed;
    const changed = allowed !== contactsAllowed || mode !== replyMode || !initialized || JSON.stringify(rows)!==JSON.stringify(next);
    if (contactsAllowed && !allowed) clearDirectory();
    contactsAllowed = allowed;
    failures = 0;
    $('health').textContent = tr('گواهی معتبر · ')+Math.round(performance.now()-start).toLocaleString(locale)+tr(' میلی‌ثانیه · ')+new Date().toLocaleTimeString(locale);
    const trusted = r.headers.get('X-JX-Trusted') === 'yes';
    $('trust').hidden = !localName || trusted;
    if (trusted && !remembered) {
      const device = await pairing.load().catch(()=>null);
      if (current !== request || !session) return;
      if (device && device.name === localName) remembered = device;
    }
    if (remembered && remembered.changed && remembered.name === localName && remembered.url === session.url) {
      remembered.changed = false;
      pairing.rememberAddress(remembered,session.url).catch(()=>{});
    }
    if (trusted) $('approval').textContent = '';
    session.name = localName;
    replyMode = mode;
    rows = next;
    initialized = true;
    if (changed) { render(); loadAliases(session); }
    if (allowed && (needNames || Date.now()>=contactsDue)) loadContacts();
    $('status').textContent = trusted && remembered ? tr('متصل · دستگاه ذخیره‌شده') : tr('متصل به اندروید');
    $('status').classList.add('online');
    $('live').textContent = trusted && remembered ? tr('متصل · ذخیره‌شده') : tr('متصل');
    $('lastSync').textContent = tr('به‌روز در ')+new Date().toLocaleTimeString(locale,{hour:'2-digit',minute:'2-digit',second:'2-digit'});
    const chats=new Set(rows.map(r=>phoneKey(r.sender))).size;
    $('chatCount').textContent = chats.toLocaleString(locale)+(english && chats===1?' chat':tr(' گفت‌وگو'));
    $('gear').hidden = true;
    finishLink();
    signalLost(false);
    $('hub').classList.add('ready');
    window.syncPhone?.();
    if($('listen').checked || !$('callsPage').hidden) pollCalls();
    $('diagnostics').hidden = true;
    if (jump) { jump = false; $('messages').scrollTop = $('messages').scrollHeight; }
  } catch (error) {
    if (current !== request || !session) return;
    // Preserve the open panel during a short LAN interruption. Never retry writes
    // or defer handling of a rejected credential.
    if(initialized && session.key && failures<3 && error.message!=='revoked' &&
       (!responseStatus || responseStatus===503 || current.signal.aborted && responseStatus===200)){
      failures++;
      $('live').textContent=tr('تلاش دوباره');
      if(failures>1)signalLost(true);
      return;
    }
    signalLost(true);
    if(linkDeadline && !responseStatus && error.message!=='revoked'){
      if(remembered)session={url:remembered.url};
      failures++;
      return;
    }
    if (remembered && responseStatus !== 503) session = {url:remembered.url};
    leaveGallery();
    clearDirectory();
    $('portrait').replaceChildren();
    $('heading').textContent=tr('پیام‌ها');
    stopCalls();
    clearRings();
    $('gear').hidden = !$('inbox').classList.contains('home');
    $('linkReason').textContent='';
    $('lastSync').textContent = tr('تلاش دوباره');
    $('live').textContent=tr('در جستجوی اندروید…');
    window.closePhonePanel?.();
    window.resetDevice?.();
    $('hub').classList.remove('ready');
    failures++;
    $('status').classList.remove('online');
    $('health').textContent = tr('اتصال برقرار نشد. شبکه و وضعیت اشتراک را بررسی کن.');
    $('move').hidden = !remembered;
    $('new').hidden = $('trust').hidden = true;
    closePicker();
    const host = new URL(session.url).hostname;
    $('status').textContent = tr('در جستجوی اندروید…');
    $('diagnostics').hidden = false;
    $('direct').hidden = !!responseStatus || !session.key;
    $('notice').hidden = true;
    $('messages').textContent = error.message === 'revoked' ? tr('آیفون تأیید نشده یا دسترسی آن حذف شده است. در اندروید وضعیت تأیید را بررسی کن.') :
      failures < 2 && !responseStatus ? tr('در حال بررسی شبکه و گواهی…') : responseStatus === 503
      ? tr('اندروید در دسترس است ولی خواندن پیامک‌ها ممکن نشد. مجوز SMS برنامه را در تنظیمات اندروید بررسی کن.')
      : responseStatus ? tr('پاسخ نامعتبر از اندروید (') + responseStatus + ').'
      : current.signal.aborted
        ? tr('اندروید در نشانی ') + host + tr(' پاسخ نداد. اشتراک را باز نگه دار و اتصال دو گوشی به یک شبکه را بررسی کن.')
        : tr('Safari نتوانست به ') + host + tr(' وصل شود. برای بررسی اتصال و گواهی، صندوق را مستقیم باز کن.');
    if(linkDeadline || error.message==='revoked') unavailable($('messages').textContent);
    initialized = false;
    rows = [];
    updateComposer();
  } finally {
    clearTimeout(timeout);
    if (current === request && session && !document.hidden) timer = setTimeout(refresh,initialized&&failures ? 1500 : failures ? Math.min(30000,1000*2**Math.min(5,failures)) : 5000);
  }
}
document.addEventListener('visibilitychange',() => {
  if (document.hidden) {stopCamera(); clearTimeout(timer);}
  else refresh();
});
window.addEventListener('pagehide',stopCamera);
window.addEventListener('online',refresh);
window.addEventListener('pageshow',event=>{ if (event.persisted) refresh(); });

function openPairingLink() {
  if (!location.hash) return;
  booting=false;
  const link = location.hash.slice(1);
  history.replaceState(null,'',location.pathname);
  if (canLeave()) { reset(); connect(link); }
}
window.addEventListener('hashchange',openPairingLink);

let opener, dialing = false, lookupRequest;
let closing;
function closeMenu(){
  const panel=$('veil').querySelector('section:not([hidden])');
  if(!panel || !panel.animate || !document.documentElement.classList.contains('flow') ||
     matchMedia('(prefers-reduced-motion: reduce)').matches)return hideSheet();
  if(closing)return;
  const exit=panel.id==='actions'?'scale(.98)':'translateY(16px) scale(.975)';
  closing=panel.animate([{opacity:1,transform:'none'},{opacity:0,transform:exit}],
    {duration:155,easing:'ease-in',fill:'forwards'});
  closing.onfinish=hideSheet;
}
// The native iOS select opens before the keyboard finishes retracting.
// Use a bottom sheet only after the pre-focus viewport has returned.
let draftViewport, simRequest=0;
function visibleHeight(){return window.visualViewport?.height || innerHeight;}
$('draft').addEventListener('focus',()=>{
  simRequest++;
  draftViewport={width:innerWidth,height:visibleHeight(),chat:conversation};
});
// WebKit can suppress the click when pointerdown is cancelled. Handle a
// stationary touch before Safari transfers focus from the composer.
let simTouch;
$('simWrap').addEventListener('touchstart',e=>{
  simTouch=e.touches.length===1 ? e.touches[0] : null;
},{passive:true});
$('simWrap').addEventListener('touchmove',e=>{
  if(simTouch && (e.touches.length!==1 || Math.hypot(e.touches[0].clientX-simTouch.clientX,
     e.touches[0].clientY-simTouch.clientY)>9))simTouch=null;
},{passive:true});
$('simWrap').addEventListener('touchend',e=>{
  if(!simTouch || !e.cancelable)return;
  simTouch=null;
  e.preventDefault();
  $('simWrap').click();
},{passive:false});
$('simWrap').onclick=()=>{
  const revision=conversation, request=++simRequest;
  const wasTyping=document.activeElement===$('draft') || document.documentElement.classList.contains('editingMessage');
  const start=performance.now();
  let stable=start, lastHeight=visibleHeight(), lastTop=window.visualViewport?.offsetTop || 0;
  $('draft').blur();
  function afterKeyboard(now){
    if(request!==simRequest || revision!==conversation || thread===null || document.hidden ||
       !$('veil').hidden || $('simWrap').hidden || document.activeElement===$('draft'))return;
    const height=visibleHeight(), top=window.visualViewport?.offsetTop || 0;
    const target=draftViewport?.chat===conversation && draftViewport.width===innerWidth ? draftViewport.height : 0;
    if(height!==lastHeight || top!==lastTop){
      stable=now;lastHeight=height;lastTop=top;
    }
    // Never open over a still-raised keyboard. Abandon a stale tap on timeout.
    if(now-start>2500)return;
    if(top>2 || height+3<target || now-stable<100 || (wasTyping && now-start<350)){
      requestAnimationFrame(afterKeyboard);
      return;
    }
    fitViewport();
    draftViewport=null;
    const sim=$('sim');
    $('simChoices').replaceChildren(...Array.from(sim.options,option=>{
      const button=document.createElement('button');
      button.append(glyph('line'),element('span',option.textContent));
      button.setAttribute('aria-pressed',String(option.selected));
      if(option.selected)button.append(glyph('tick'));
      button.onclick=()=>{
        if(option.parentElement===sim){
          sim.value=option.value;
          $('simName').textContent=option.textContent;
        }
        closeMenu();
      };
      return button;
    }));
    $('simWrap').focus({preventScroll:true});
    sheet('simPanel');
  }
  requestAnimationFrame(afterKeyboard);
};
$('cancelSim').onclick=closeMenu;
function sheet(id) {
  simRequest++;
  opener = document.activeElement;
  document.activeElement?.blur();
  $('veil').hidden = false;
  $(id).hidden = false;
  document.querySelector('main').classList.add('sheetOpen');
  document.querySelector('main').setAttribute('aria-hidden','true');
  const scroller = $(id).querySelector('.scroll');
  if (scroller) scroller.scrollTop = 0;
  $(({picker:'closePicker',settings:'done',messageSettings:'msgDone',actions:'closeAction',simPanel:'cancelSim'})[id]).focus({preventScroll:true});
}
function dismiss() {
  if ($('veil').hidden) return;
  if(closing){
    closing.onfinish=null;
    closing.cancel();
    closing=null;
  }
  chosen=null;
  $('nickname').value=$('profileNumber').textContent=$('profileName').textContent=$('profileAvatar').textContent='';
  $('simPanel').hidden=$('actions').hidden=$('messageSettings').hidden = $('settings').hidden = $('veil').hidden = $('picker').hidden = true;
  document.querySelector('main').classList.remove('sheetOpen');
  document.querySelector('main').removeAttribute('aria-hidden');
  if (opener && !opener.hidden) opener.focus({preventScroll:true});
  settle();
}
function closePicker() {

  if (!$('picker').hidden) dismiss();
  $('searchContact').value = $('number').value = $('contacts').textContent = '';
}
function hideSheet() { closePicker(); dismiss(); }
$('gear').onclick = () => {
  $('check').hidden = $('disconnect').hidden = !session;
  $('results').hidden = true;
  $('ping').hidden = !session || !(session.name || remembered);
  $('reconnect').hidden = !!session;
  if (!initialized) $('health').textContent = session ? tr('در انتظار اتصال') : tr('اتصال قطع است');
  sheet('settings');
};
// Probe only the paired phone's two local addresses. Never attach credentials.
$('ping').onclick = async () => {
  const button = $('ping'), result = $('results');
  const device = remembered || session;
  const name = device && device.name;
  if (!device || !/^jx-[a-f0-9]{8}-[a-f0-9]{3}\.local$/.test(name)) return;
  button.disabled = true;
  result.hidden = false;
  result.textContent = tr('در حال بررسی IP و نام محلی…');
  const controller = new AbortController();
  const timeout = setTimeout(()=>controller.abort(),4500);
  const probe = async url => {
    try {
      const response = await fetch(new URL('/ping',url), {signal:controller.signal,
        credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer'});
      return response.ok && (await response.json()).status === 'pong';
    } catch { return false; }
  };
  const [ip,local] = await Promise.all([probe(device.url),probe('https://'+name+':43871')]);
  clearTimeout(timeout);
  button.disabled = false;
  result.textContent = ip && local ? tr('هر دو مسیر IP و نام محلی پاسخ دادند.') :
    ip ? tr('IP پاسخ داد. نام محلی در دسترس نیست. اتصال با IP امکان‌پذیر است.') :
    local ? tr('نام محلی پاسخ داد. IP قبلی در دسترس نیست. اتصال دوباره را بزن.') :
    tr('پاسخ امن دریافت نشد. اشتراک اندروید، وای‌فای، گواهی و دسترسی محلی VPN را بررسی کن.');
};
$('check').onclick = () => {
  $('health').textContent = tr('در حال بررسی…');
  if($('inbox').classList.contains('linkFailed')){hideSheet();beginLink();}
  else refresh();
};
$('done').onclick = $('msgDone').onclick = closeMenu;
$('msgPrefs').onclick = () => sheet('messageSettings');
$('veil').onclick = e=>{ if (e.target === $('veil')) closeMenu(); };
document.addEventListener('keydown',e=>{
  if ($('veil').hidden) return;
  if (e.key === 'Escape') hideSheet();
  if (e.key !== 'Tab') return;
  const nodes = [...$('veil').querySelectorAll('button,input,summary')].filter(n=>n.getClientRects().length && !n.disabled);
  const first = nodes[0], last = nodes[nodes.length-1];
  if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
  else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
});
function listContacts(preserve=false) {
  const box = $('contacts');
  const oldTop=preserve===true?box.scrollTop:0;
  box.textContent = '';
  const term = ascii($(dialing?'number':'searchContact').value.toLowerCase().trim());
  const digits = term.replace(/[ ()-]/g,'');
  const seen = new Set();
  const choices = contacts.map(c=>({...c,shared:true}));
  for (const r of rows) {
    if (!r.sent && /^\+?\d{8,15}$/.test(r.sender)) choices.push({name:'',number:r.sender});
  }
  for (const {name:original,number,shared} of choices) {
    const key = phoneKey(number);
    const name=aliases.get(key)||original;
    if (seen.has(key) || !(name.toLowerCase().includes(term) || number.includes(digits) || key.includes(digits) ||
        (/^09/.test(key) && ('+98'+key.slice(1)).includes(digits)))) continue;
    seen.add(key);
    const pick = document.createElement('button');
    const info = element('span','','person');
    if (name) info.append(element('b',name));
    info.append(element('span',display(number),'phone'));
    pick.append(avatar(name || number,number),info);
    pick.onclick = () => {
      closePicker();
      enter(number,original,shared);
      if (!$('controls').hidden) $('draft').focus({preventScroll:true});
    };
    box.append(pick);
  }
  if (!box.children.length) box.append(element('p',tr('شماره‌ای در مخاطبین مجاز یا پیام‌های دریافتی پیدا نشد.'),'empty'));
  if (!contactsAllowed) box.prepend(element('p',tr('برای دیدن همهٔ مخاطبین، اشتراک مخاطبین را در اندروید روشن کن.'),'hint'));
  box.scrollTop = oldTop;
}
function mode(pad) {
  $('searchContact').blur();
  dialing = pad;
  $('dial').hidden = !pad;
  $('lookup').hidden = pad;
  $('numbers').setAttribute('aria-pressed',String(pad));
  $('people').setAttribute('aria-pressed',String(!pad));
  listContacts();
}
$('numbers').onclick = ()=>mode(true);
$('people').onclick = ()=>mode(false);
let soundOn = true, audioContext;
try { soundOn = localStorage.getItem('jx-tone') !== 'off'; } catch {}
function updateSound() {
  $('toneEnabled').checked = soundOn;
  $('dialSound').setAttribute('aria-pressed',String(soundOn));
  $('dialSound').setAttribute('aria-label',soundOn ? tr('صدای کلید روشن') : tr('صدای کلید خاموش'));
  $('dialSound').querySelector('use').setAttribute('href',soundOn?'#soundOn':'#mute');
  $('sound').setAttribute('aria-pressed',String(soundOn));
  $('sound').querySelector('use').setAttribute('href',soundOn?'#soundOn':'#mute');
  $('sound').querySelector('span').textContent = soundOn ? tr('صدای کلید روشن') : tr('صدای کلید خاموش');
}
updateSound();
$('sound').onclick = () => {
  soundOn = !soundOn;
  try { localStorage.setItem('jx-tone',soundOn?'on':'off'); } catch {}
  updateSound();
};
$('dialSound').onclick=()=>{$('sound').click();if(soundOn)tone('5');};
$('toneEnabled').onchange = () => $('sound').click();
// Capture the pointer on the wrapper so Safari's native thumb and the
// scrolling settings sheet never compete for the same horizontal drag.
for(const track of document.querySelectorAll('.glassTrack')){
  const input=track.querySelector('input');
  let drag;
  function move(e){
    if(drag?.id!==e.pointerId)return;
    const fraction=Math.max(0,Math.min(1,(e.clientX-drag.left-14.5)/(drag.width-29)));
    const value=Math.round(+input.min+fraction*(input.max-input.min));
    if(+input.value===value)return;
    input.value=value;
    input.dispatchEvent(new Event('input',{bubbles:true}));
  }
  track.onpointerdown=e=>{
    if(!e.isPrimary || e.button!==0 || input.disabled)return;
    e.preventDefault();
    const {left,width}=track.getBoundingClientRect();
    drag={id:e.pointerId,left,width,initial:input.value};
    track.setPointerCapture(e.pointerId);
    track.classList.add('dragging');
    move(e);
  };
  track.onpointermove=move;
  track.onpointerup=track.onpointercancel=track.onlostpointercapture=e=>{
    if(drag?.id!==e.pointerId)return;
    if(e.type==='pointerup')move(e);
    else{
      input.value=drag.initial;
      input.dispatchEvent(new Event('input',{bubbles:true}));
    }
    track.classList.remove('dragging');
    drag=null;
  };
}
function fillRange(input){
  input.style.setProperty('--value',100*(input.value-input.min)/(input.max-input.min)+'%');
}
function applyTextSize() {
  fillRange($('textSize'));
  $('sizeValue').textContent = Number($('textSize').value).toLocaleString(locale);
  document.documentElement.style.setProperty('--sms-size',$('textSize').value+'px');
}
for (const id of ['showText','showBanner','textSize']) {
  const input = $(id), prop = id==='textSize'?'value':'checked';
  try {
    const value = JSON.parse(localStorage.getItem('jx-'+id));
    if (value !== null) input[prop] = value;
  } catch {}
  input.oninput = () => {
    try { localStorage.setItem('jx-'+id,JSON.stringify(input[prop])); } catch {}
    if (id==='textSize') applyTextSize();
    if (id==='showText' && initialized) render();
    if (!$('showBanner').checked) $('notice').hidden = true;
  };
}
applyTextSize();
let activeTone;
function tone(key){
  if(!soundOn)return;
  try{
    const Audio=window.AudioContext||window.webkitAudioContext;
    if(!audioContext || audioContext.state==='closed')audioContext=new Audio();
    const ctx=audioContext;
    if(ctx.state!=='running')ctx.resume().catch(()=>{});
    const i='123456789+0'.indexOf(key), at=ctx.currentTime;
    if(activeTone && activeTone.context===ctx){
      activeTone.cancelScheduledValues(at);
      activeTone.setTargetAtTime(0,at,.002);
    }
    // Standard keypad frequencies and a short sustain. One shared envelope
    // limits the pair's peak and fades the preceding tone on fast taps.
    const gain=ctx.createGain();
    activeTone=gain.gain;
    gain.connect(ctx.destination);
    gain.gain.setValueAtTime(0,at);
    gain.gain.linearRampToValueAtTime(.29,at+.006);
    gain.gain.setValueAtTime(.29,at+.085);
    gain.gain.exponentialRampToValueAtTime(.0001,at+.155);
    for(const hz of [[697,770,852,941][Math.floor(i/3)],[1209,1336,1477][i%3]]){
      const osc=ctx.createOscillator();
      osc.frequency.value=hz;
      osc.connect(gain);
      osc.start(at);osc.stop(at+.16);
    }
  }catch{}
}
for (const digit of '123456789+0') {
  const key = element('button',digit);
  if(digit==='+')key.id='smsPlus';
  key.onclick = () => {
    const field = $('number');
    if (field.value.length >= 16 || (digit==='+' && field.value)) return;
    tone(digit);
    field.value += digit;
    listContacts();
  };
  $('pad').append(key);
}
$('pad').append($('erase'));
$('erase').onclick = () => { $('number').value = $('number').value.slice(0,-1); listContacts(); };
$('closePicker').onclick = closeMenu;
$('number').oninput = $('searchContact').oninput = listContacts;
$('new').onclick = () => {
  sheet('picker');
  mode(false);
  loadContacts();
};
async function loadContacts() {
  const active = session;
  if (!contactsAllowed || lookupRequest || !active?.key) return;
  const controller = new AbortController();
  contactsDue=Date.now()+15000;
  lookupRequest = controller;
  const done=contacts.length ? null : localWait($('pickTitle'));
  const timeout = setTimeout(()=>controller.abort(),9000);
  try {
    const r = await fetch(new URL('/contacts',active.url),{credentials:'omit',cache:'no-store',
      redirect:'error',signal:controller.signal,headers:{Authorization:'Bearer '+active.key}});
    if (!r.ok) throw Error();
    const data = await r.json();
    if (active !== session || !contactsAllowed || lookupRequest !== controller) return;
    contactsDue=Date.now()+120000;
    contacts = data.filter(c=>typeof c.name==='string' && typeof c.number==='string');
    names.clear();photos.clear();
    contacts.sort((a,b)=>Number(!!b.name.trim())-Number(!!a.name.trim()));
    for (const c of contacts) {
      const key=phoneKey(c.number);
      if(typeof c.photo==="string")photos.set(key,c.photo);
      if (!names.has(key)) names.set(key,c.name);
    }
    render();
    if (!$('picker').hidden) listContacts(true);
    window.syncCallContacts?.();
  } catch {
    if (!$('picker').hidden && lookupRequest === controller)
      $('contacts').prepend(element('p',tr('خواندن مخاطبین ممکن نشد.'),'hint'));
  } finally { clearTimeout(timeout); done?.(); if (lookupRequest===controller) lookupRequest=null; }
}
$('remember').onclick = async () => {
  const active = session;
  const controller = new AbortController();
  const timeout = setTimeout(()=>controller.abort(),10000);
  $('remember').disabled = true;
  try {
    const code = await pairing.enroll(active,active.name,controller.signal);
    if (active !== session) return;
    $('approval').textContent = code ? tr('این کد را روی اندروید مقایسه و تأیید کن · ')+code : tr('ذخیره شد');
  } catch {
    $('approval').textContent = tr('ذخیره انجام نشد. دسترسی دستگاه قبلی و فضای ذخیره‌سازی مرورگر را بررسی کن.');
  } finally { clearTimeout(timeout); $('remember').disabled = false; }
};
async function restore(manual) {
  const device = await pairing.load().catch(()=>null);
  if(!manual && !booting)return;
  booting=false;
  if (!device || session) {
    if(!manual&&!session){ finishLink(); show(installed ? 'pair' : 'install'); }
    if (manual) $('health').textContent = session ? tr('ابتدا اتصال فعلی را قطع کن.') : tr('دستگاه ذخیره نشده است.');
    return;
  }
  stopCamera();
  hideSheet();
  remembered = device;
  const usb=desktop&&window.__jxUSB&&parseLink('https://'+window.__jxUSB+':43871/#'+'a'.repeat(43));
  if (usb&&device.desktop&&device.url!==usb.url) {
    remembered.previous=device.url;
    remembered.url=usb.url;
    remembered.changed=true;
  }
  session = {url:device.url};
  show('inbox');
  $('status').textContent = tr('در جستجوی اندروید…');
  beginLink();
}
$('pcRequest').onclick=async()=>{
  const addr=parseLink('https://'+$('pcIp').value.trim()+':43871/#'+'a'.repeat(43));
  const msg=$('pcState');
  if(!addr){msg.textContent=tr('IP خصوصی اندروید را وارد کن.');return;}
  const ctrl=new AbortController(),timer=setTimeout(()=>ctrl.abort(),12000);
  $('pcRequest').disabled=$('pcFinish').hidden=true;
  msg.textContent=tr('در حال بررسی اتصال…');
  try{
    const code=await pairing.enroll({url:addr.url},'',ctrl.signal,true);
    msg.textContent=tr('فقط اگر کد یکی است در اندروید تأیید کن')+' · '+code;
    $('pcFinish').hidden=false;
    if(window.__jxDesktop)window.waitPcApproval?.(addr.url);
  }catch{msg.textContent=tr('گواهی، IP و مهلت اتصال ویندوز را بررسی کن.');}
  finally{clearTimeout(timer);$('pcRequest').disabled=false;}
};
$('pcFinish').onclick=()=>restore(true);
$('reconnect').onclick = () => restore(true);
$('forget').onclick = async () => {
  if (!canLeave() || !confirm(tr('کلید این مرورگر حذف شود؟ روی اندروید هم «حذف آیفون» را بزن.'))) return;
  try { await pairing.forget(); reset(tr('دستگاه فراموش شد.')); }
  catch { $('updateStatus').textContent = tr('حذف کلید انجام نشد.'); }
};
$('changeIp').onclick = () => {
  const parsed = parseLink('https://'+$('ip').value.trim()+':43871/#'+'a'.repeat(43));
  if (!parsed || !remembered) { $('linkReason').textContent = tr('IP خصوصی اندروید را وارد کن.'); return; }
  remembered.url = parsed.url;
  remembered.changed = true;
  session = {url:parsed.url};
  beginLink();
};


// iOS can pan the visual viewport without resizing the layout viewport.
// Apply its height and offset together, including intermediate keyboard frames.
let viewportFrame=0, settleTimer;
function fitViewport() {
  const view=window.visualViewport;
  const height=view ? view.height : innerHeight;
  if(height<100)return;
  const root=document.documentElement;
  const chat=thread!==null && !$('inbox').hidden;
  const typing=chat && document.activeElement===$('draft');
  // Rubber-banding also emits visualViewport.scroll. Never treat it as
  // keyboard movement or write scrollTop during a native swipe.
  const room=Math.max(0,Math.max(innerHeight,root.clientHeight)-height);
  const top=view && (chat||room>80) ? Math.min(room,Math.max(0,view.offsetTop)) : 0;
  root.classList.toggle('editingMessage',typing);
  if(root.style.getPropertyValue('--top')!==top+'px')root.style.setProperty('--top',top+'px');
  if(root.style.getPropertyValue('--height')===height+'px')return;
  const list=$('messages');
  const pinned=typing && list.scrollHeight-list.scrollTop-list.clientHeight<2;
  root.style.setProperty('--height',height+'px');
  // Height media queries still see the full screen on iOS.
  $('inbox').classList.toggle('shortChat',height<530);
  $('inbox').classList.toggle('tinyChat',height<265);
  if(pinned)list.scrollTop=list.scrollHeight;
}
function scheduleViewport(){
  if(viewportFrame)return;
  viewportFrame=requestAnimationFrame(()=>{
    viewportFrame=0;
    fitViewport();
  });
}
function settle() {
  clearTimeout(settleTimer);
  scheduleViewport();
  // Safari sometimes reports its final offset after the last resize event.
  settleTimer=setTimeout(()=>{
    scheduleViewport();
  },400);
}
fitViewport();
if(window.visualViewport){
  visualViewport.addEventListener('resize',scheduleViewport);
  visualViewport.addEventListener('scroll',scheduleViewport);
}
window.addEventListener('resize',scheduleViewport);
window.addEventListener('orientationchange',settle);
$('draft').addEventListener('focus',settle);
document.addEventListener('focusout',settle);
window.addEventListener('pageshow',settle);
document.addEventListener('visibilitychange',()=>{ if (!document.hidden) settle(); });
if ('scrollRestoration' in history) history.scrollRestoration = 'manual';
let swipe = null;
const inbox = $('inbox');
// Safari 15 predates overscroll-behavior. Block only outward edge drags,
// without replacing native scrolling, inertia, horizontal gestures or zoom.
if(!CSS.supports('overscroll-behavior-y','none')){
  let edge;
  document.addEventListener('touchstart',e=>{
    edge=null;
    if(e.touches.length!==1 || (inbox.hidden && $('veil').hidden) ||
       e.target.closest('.zoomable,video,input[type=range],.glassTrack,.volumeTrack'))return;
    const t=e.touches[0];
    const containers=[];
    for(let n=e.target;n && n!==document.body;n=n.parentElement){
      if(n.matches('textarea,#hub,#messages,#callsPage,#accessPanel,#tiles,.scroll,#contacts,#diagnostics') &&
         n.scrollHeight>n.clientHeight+1)containers.push(n);
    }
    edge={x:t.clientX,y:t.clientY,containers};
  },{passive:true});
  document.addEventListener('touchmove',e=>{
    if(!edge || !e.cancelable || e.touches.length!==1)return;
    const t=e.touches[0], dy=t.clientY-edge.y;
    if(Math.abs(dy)<=Math.abs(t.clientX-edge.x))return;
    if(!edge.containers.some(n=>dy>0 ? n.scrollTop>0 : n.scrollTop+n.clientHeight<n.scrollHeight-1))
      e.preventDefault();
    edge.y=t.clientY;
    edge.x=t.clientX;
  },{passive:false});
}
inbox.addEventListener('touchstart',e=>{
  swipe = null;
  if ($('inbox').classList.contains('home') && $('callsPage').hidden && $('winPanel').hidden || !$('veil').hidden || e.touches.length!==1 ||
      e.target.closest('button:not(.row),input,textarea,select,#callTabs') || window.getSelection()?.toString()) return;
  const t = e.touches[0];
  swipe = {x:t.clientX,y:t.clientY,time:Date.now()};
},{passive:true});
inbox.addEventListener('touchmove',e=>{
  if (swipe && (e.touches.length!==1 || Math.abs(e.touches[0].clientY-swipe.y)>45)) swipe=null;
},{passive:true});
inbox.addEventListener('touchcancel',()=>{swipe=null;});
inbox.addEventListener('touchend',e=>{
  const start = swipe;
  swipe = null;
  if (!$('veil').hidden || !start || Date.now()-start.time > 800 || !e.changedTouches.length) return;
  const dx = e.changedTouches[0].clientX-start.x;
  if (dx > Math.min(85,innerWidth*.19) && dx>2.5*Math.abs(start.y-e.changedTouches[0].clientY)) { if(window.backFromLaptop?.())return; if(thread!==null) $('back').click(); else if (inbox.classList.contains('searching')) cancelSearch(); else home(); }
},{passive:true});

$('rescan').onclick=$('newPair').onclick=()=>{
  if(canLeave()) reset(tr('در اندروید «QR جدید» را بزن و کد صندوق را اسکن کن.'));
};
const systemDark=matchMedia('(prefers-color-scheme: dark)');
let themeMode='auto', wallpaperUrl;
function setTheme(mode) {
  themeMode=mode;
  const dark=mode==='dark' || (mode==='auto' && systemDark.matches);
  document.documentElement.style.colorScheme=dark?'dark':'light';
  document.documentElement.classList.toggle('dark',dark);
  for (const meta of document.querySelectorAll('meta[name="theme-color"]')) meta.content=dark?'#0d1930':'#e1efff';
  for (const button of $('theme').children) button.setAttribute('aria-pressed',String(button.dataset.mode===mode));
}
for (const button of $('theme').children) button.onclick=()=>{
  setTheme(button.dataset.mode);
  try {localStorage.setItem('jx-theme',themeMode);}catch{}
};
systemDark.addListener(()=>setTheme(themeMode));
function wallpaper(encoded) {
  const root=document.documentElement;
  if (wallpaperUrl) URL.revokeObjectURL(wallpaperUrl);
  wallpaperUrl=null;
  root.style.removeProperty('--picture');
  root.classList.toggle('customWall',!!encoded);
  $('clearWall').hidden=!encoded;
  if (!encoded) return;
  const bytes=Uint8Array.from(atob(encoded),c=>c.charCodeAt(0));
  wallpaperUrl=URL.createObjectURL(new Blob([bytes],{type:'image/jpeg'}));
  root.style.setProperty('--picture','url("'+wallpaperUrl+'")');
}
try {
  themeMode=localStorage.getItem('jx-theme')||'auto';
  wallpaper(localStorage.getItem('jx-wall'));
} catch {}
setTheme(themeMode);
$('chooseWall').onclick=()=>$('wallFile').click();
$('clearWall').onclick=()=>{
  wallpaper(null);
  try {localStorage.removeItem('jx-wall');}catch{}
  $('wallStatus').textContent='';
};
$('wallFile').onchange=async e=>{
  const file=e.target.files[0];
  e.target.value='';
  if (!file) return;
  const url=URL.createObjectURL(file);
  $('chooseWall').disabled=true;
  try {
    const img=new Image();
    img.src=url;
    await img.decode();
    const canvas=document.createElement('canvas');
    const scale=Math.min(1,1440/Math.max(img.naturalWidth,img.naturalHeight));
    canvas.width=Math.max(1,Math.round(img.naturalWidth*scale));
    canvas.height=Math.max(1,Math.round(img.naturalHeight*scale));
    canvas.getContext('2d').drawImage(img,0,0,canvas.width,canvas.height);
    const encoded=canvas.toDataURL('image/jpeg',.84).split(',')[1];
    if (!encoded) throw Error();
    localStorage.setItem('jx-wall',encoded);
    wallpaper(encoded);
    $('wallStatus').textContent=tr('عکس در همین مرورگر ذخیره شد.');
  } catch { $('wallStatus').textContent=tr('ذخیره نشد. یک عکس کوچک‌تر با فرمت JPEG انتخاب کن.'); }
  finally {URL.revokeObjectURL(url);$('chooseWall').disabled=false;}
};
const effects={motion:'moving',transitions:'flow',signals:'animated',frosted:'frosted',reflections:'lit'};
const appearance=['alpha','blur','tint',...Object.keys(effects)];
function paint(){
  const root=document.documentElement;
  root.style.setProperty('--opacity',String(1-Number($('alpha').value)/100));
  root.style.setProperty('--fog',$('blur').value+'px');
  root.style.setProperty('--tint',$('tint').value);
  $('alphaValue').textContent = Number($('alpha').value).toLocaleString(locale)+tr('٪');
  $('blurValue').textContent = Number($('blur').value).toLocaleString(locale);
  fillRange($('alpha'));
  fillRange($('blur'));
  $('blur').disabled=!$('frosted').checked;
  for(const [id,cls] of Object.entries(effects)){
    root.classList.toggle(cls,$(id).checked && (id!=='frosted' || +$('blur').value>0));
  }
}
for(const id of appearance){
  const input=$(id), prop=input.type==='checkbox'?'checked':'value';
  try{
    const val=JSON.parse(localStorage.getItem('glass-'+id));
    if(val!==null)input[prop]=val;
    // Before 0.14 a single switch controlled all movement.
    else if(id==='transitions' || id==='signals')input.checked=$('motion').checked;
  }catch{}
  input.oninput=()=>{
    paint();
    try{
      localStorage.setItem('glass-'+id,JSON.stringify(input[prop]));
      if(id==='motion')for(const key of ['transitions','signals'])
        localStorage.setItem('glass-'+key,JSON.stringify($(key).checked));
    }catch{}
  };
}
$('defaults').onclick=()=>{
  for(const id of appearance){
    const input=$(id);
    if(input.type==='checkbox')input.checked=input.defaultChecked;
    else input.value=input.defaultValue;
    try{localStorage.removeItem('glass-'+id);}catch{}
  }
  paint();
};
paint();
// A passive edge highlight. Scroll position, acceleration and direction stay native.
for(const id of ['callsPage','hub','accessPanel','messages']){
  const el=$(id);
  let start;
  const clear=()=>{start=null;inbox.classList.remove('dragLight');};
  el.addEventListener('touchstart',e=>{
    clear();
    if(e.touches.length===1 && el.scrollTop<=0 && document.documentElement.classList.contains('moving') &&
       !matchMedia('(prefers-reduced-motion: reduce)').matches &&
       !e.target.closest('input,textarea,.volumeTrack,.glassTrack'))start=e.touches[0];
  },{passive:true});
  el.addEventListener('touchmove',e=>{
    if(!start)return;
    if(e.touches.length!==1||el.scrollTop>0)return clear();
    const dy=e.touches[0].clientY-start.clientY;
    if(dy<0||Math.abs(e.touches[0].clientX-start.clientX)>Math.max(8,dy))return clear();
    inbox.style.setProperty('--shine',String(Math.min(.96,dy/95)));
    inbox.classList.add('dragLight');
  },{passive:true});
  el.addEventListener('touchend',clear,{passive:true});
  el.addEventListener('touchcancel',clear,{passive:true});
  window.addEventListener('pagehide',clear);
}
// Avoid a synthetic click after a held button becomes a vertical drag.
for(const id of ['hub','callsPage','accessPanel']){
  const scroller=$(id);
  let press;
  scroller.addEventListener('touchstart',e=>{
    const control=e.target.closest('button,[role=button]');
    press=control && e.touches.length===1 ? {control,y:e.touches[0].clientY} : null;
  },{passive:true});
  scroller.addEventListener('touchmove',e=>{
    if(press && e.touches.length===1 && Math.abs(e.touches[0].clientY-press.y)>9){
      press.moved=true;
      scroller.classList.add('panning');
    }
  },{passive:true});
  const release=()=>{
    scroller.classList.remove('panning');
    if(press)press.until=performance.now()+400;
  };
  scroller.addEventListener('touchend',release,{passive:true});
  scroller.addEventListener('touchcancel',release,{passive:true});
  scroller.addEventListener('scroll',()=>{if(press?.moved)release();},{passive:true});
  window.addEventListener('pageshow',()=>{press=null;release();});
  scroller.addEventListener('click',e=>{
    if(press?.moved && e.detail && press.control.contains(e.target) && performance.now()<press.until){
      e.preventDefault();e.stopPropagation();
    }
    press=null;
  },true);
}
// Locate the light once per press. No frame loop, motion sensor or scroll listener.
document.addEventListener('pointerdown',event=>{
  if(!event.isPrimary || !$('reflections').checked || !$('motion').checked ||
     matchMedia('(prefers-reduced-motion: reduce)').matches)return;
  const card=event.target.closest('.apps button,#device,.round');
  if(!card)return;
  const box=card.getBoundingClientRect();
  card.style.setProperty('--light-x',event.clientX-box.left+'px');
  card.style.setProperty('--light-y',event.clientY-box.top+'px');
},{passive:true});
const {showLibrary:gallery,leave:leaveGallery} = setupGallery();
async function media(path,controller){
  const response=await fetch(new URL(path,session.url),{headers:{Authorization:'Bearer '+session.key},
    credentials:'omit',cache:'no-store',redirect:'error',signal:controller.signal});
  if(!response.ok)throw Error();
  return response;
}

function home(){
  window.closePhonePanel?.();
  $('inbox').classList.remove('dragLight');
  $('inbox').classList.add('home');
  $('gear').hidden = initialized;
  $('callsPage').hidden=true;
  $('hub').hidden=false;
  $('inbox').scrollTop=0;
  settle();
}
function messagesApp(){
  window.closePhonePanel?.();
  $('inbox').classList.remove('home');
  $('gear').hidden = true;
  $('callsPage').hidden=true;
  settle();
}
$('goHome').onclick=()=>{cancelSearch();home();};
$('smsApp').onclick=messagesApp;
$('preferences').onclick=()=>$('gear').click();
$('callBack').onclick=home;
let callTimer,callRequest,wasRinging = false;
function updateAlertState() {
  $('alertState').textContent = $('listen').checked?tr('هشدار روشن'):tr('هشدار خاموش');
}
function clearRings() {
  wasRinging = false;
  $('recent').replaceChildren();
  $('noCalls').hidden = false;
}
function recordRing(status) {
  if (status==='ringing' && !wasRinging) {
    const row = element('li',tr('زنگ ورودی'));
    const time = new Date();
    row.append(element('time',time.toLocaleTimeString(locale,{hour:'2-digit',minute:'2-digit',second:'2-digit'})));
    $('recent').prepend(row);
    if ($('recent').childElementCount>30) $('recent').lastElementChild.remove();
    $('noCalls').hidden = true;
  }
  wasRinging = status==='ringing';
}
function stopCalls(){
  window.showCallActions?.({});
  clearTimeout(callTimer);
  if(callRequest)callRequest.abort();
  callRequest=null;
  $('ring').hidden=true;
}
async function pollCalls(){
  if(callRequest || !session?.key || document.hidden || (!$('listen').checked && $('callsPage').hidden))return;
  clearTimeout(callTimer);
  const c=callRequest=new AbortController();
  const timeout=setTimeout(()=>c.abort(),4000);
  try{
    const data=await (await media('/call',c)).json(),{status}=data;
    if(callRequest!==c)return;
    window.showCallActions?.(data);
    recordRing(status);
    $('callStatus').textContent=status==='active'?tr('تماس روی اندروید'):status==='ringing'?tr('تماس ورودی'):status==='idle'?tr('آمادهٔ دریافت تماس'):tr('هشدار تماس را در تنظیمات اندروید روشن کن.');
    $('ring').hidden=status!=='ringing'||!$('listen').checked;
  }catch{if(callRequest===c){window.showCallActions?.({});$('ring').hidden=true;$('callStatus').textContent=tr('دسترسی به اندروید برقرار نیست.');}}
  finally{
    clearTimeout(timeout);
    if(callRequest===c){callRequest=null;callTimer=setTimeout(pollCalls,1800);}
  }
}
$('callApp').onclick=()=>{
 $('hub').hidden=true;$('callsPage').hidden=false;$('callsPage').scrollTop=0;window.fetchHistory?.();
 $('callStatus').textContent=tr('بررسی اتصال…');pollCalls();
};
$('ring').onclick=()=>{if(canLeave()){leaveGallery();hideSheet();if(thread!==null)$('back').click();home();$('callApp').click();}};
try{$('listen').checked=localStorage.getItem('jx-call')==='true';}catch{}
updateAlertState();
$('listen').onchange=()=>{
 updateAlertState();
 try{localStorage.setItem('jx-call',String($('listen').checked));}catch{}
 stopCalls();pollCalls();
};
document.addEventListener('visibilitychange',()=>document.hidden?stopCalls():pollCalls());
window.addEventListener('pageshow',settle);
for (const button of document.querySelectorAll('[data-lang]')) button.onclick=()=>{
  english=button.dataset.lang==='en';
  try {localStorage.setItem('jx-language',button.dataset.lang);}catch{}
  localizeShell();
  window.localizeModel?.();
  updateSound();updateAlertState();paint();applyTextSize();
  $('results').hidden=true;
  $('wallStatus').textContent='';
  delete $('sim').dataset.list;
  if (initialized) render();
  if (session) refresh();
  else $('health').textContent=tr('اتصال قطع است');
  $('update').click();
};
if(location.hash){booting=false;openPairingLink();}
else {
  // Safari may stall opening IndexedDB. Pairing must still be reachable.
  setTimeout(()=>{
    if(!booting || session)return;
    booting=false;
    finishLink();
    show(installed ? 'pair' : 'install');
  },10000);
  restore(false);
}
