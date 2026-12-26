'use strict';

// Android returns pages of opaque IDs, with optional media flags.
// Only attach buttons and thumbnail blobs for rows intersecting the viewport.
function setupGallery() {
  const panel = $('library'), tiles = $('tiles'), grid = $('grid'), box = $('preview');
  const progress = $('progress'), hint = $('galleryHint');
  const visible = new Map();
  const ids = [], details=new Map(), trash=$('trashMedia');
  let trashPoll;
  async function remove(id,owner,request){
    if(owner!==viewer)return;
    if(!request&&!confirm(tr('این مورد به سطل زبالهٔ اندروید منتقل شود؟')))return;
    trash.disabled=true;
    try{
      const d=await window.requestMediaTrash(request?{request}:{id});
      if(owner!==viewer)return;
      if(d.status==='removed'){showLibrary();return;}
      if(d.status==='prompt'||d.status==='waiting'){
        progress.textContent=tr('منتظر تأیید اندروید؛ اعلان را باز کن.');
        trashPoll=setTimeout(()=>remove(id,owner,request||d.request),1600);
        return;
      }
      if(d.status!=='cancelled')throw Error();
      progress.textContent=tr('درخواست لغو شد.');
    }catch{if(owner===viewer)progress.textContent=tr('حذف تأیید نشد. گالری را تازه کن.');}
    if(owner===viewer)trash.disabled=false;
  }
  let listing, viewer, frame, complete, reading, failed, scrollPosition = 0;
  let stride = 0, columns = 3, scrolling;
  const gap = 4;
  const number = n => n.toLocaleString(locale);

  function icon(name) {
    const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
    const use = document.createElementNS(svg.namespaceURI,'use');
    use.setAttribute('href','#'+name);
    svg.append(use);
    svg.setAttribute('aria-hidden','true');
    return svg;
  }
  function status() {
    if (!box.hidden) return;
    progress.textContent = ids.length ? number(ids.length)+(complete?tr(' مورد'):tr(' مورد تا اینجا')) :
      reading ? tr('دریافت از اندروید…') : '';
    hint.hidden = !(failed || (complete && !ids.length));
    hint.textContent = failed ? tr('فهرست دریافت نشد. دوباره تازه‌سازی کن.') :
      panel.dataset.permission === 'disabled' ? tr('دسترسی گالری را در تنظیمات اندروید روشن کن.') :
      tr('رسانه‌ای پیدا نشد. دسترسی به عکس‌ها و ویدیوها را در اندروید بررسی کن.');
    $('reloadMedia').classList.toggle('busy',reading);
  }
  async function nextPage() {
    if (!listing || reading || complete || failed) return;
    const owner = listing;
    reading = true;
    const done=localWait(progress);
    status();
    const timeout = setTimeout(()=>owner.abort(),15000);
    try {
      const page = await (await media('/gallery?offset='+ids.length+'&details=1',owner)).json();
      if (listing !== owner) return;
      if (!Array.isArray(page) || page.length > 48 || page.some(d=>typeof d!=='string'&&typeof d?.id!=='string')) throw Error();
      for(const d of page){
        if(typeof d==='string')ids.push(d);
        else{details.set(d.id,d);ids.push(d.id);}
      }
      complete = page.length < 48;
    } catch {
      if (listing === owner) failed = true;
    } finally {
      done();
      clearTimeout(timeout);
      if (listing === owner) {
        reading = false;
        // Publish the new count only once its last row is reachable.
        if (box.hidden && !document.hidden) {
          cancelAnimationFrame(frame);
          layout();
        }
        status();
      }
    }
  }
  function dispose(index, tile) {
    visible.delete(index);
    if (tile.request) tile.request.abort();
    if (tile.url) URL.revokeObjectURL(tile.url);
    tile.button.remove();
  }
  function clearTiles() {
    visible.forEach((tile,index)=>dispose(index,tile));
  }
  async function thumbnail(index, tile) {
    const request = tile.request = new AbortController();
    const timeout = setTimeout(()=>request.abort(),12000);
    const unavailable = () => {
      if (visible.get(index) !== tile) return;
      tile.button.replaceChildren(icon('landscape'));
      tile.button.setAttribute('aria-label',tr('باز کردن مورد ')+number(index+1)+tr(' بدون پیش‌نمایش'));
    };
    try {
      const response = await media('/media?thumb=1&id='+encodeURIComponent(ids[index]),request);
      const blob = await response.blob();
      if (visible.get(index) !== tile || request.signal.aborted) return;
      const img = new Image();
      img.alt = '';
      img.decoding = 'async';
      img.onerror = unavailable;
      img.src = tile.url = URL.createObjectURL(blob);
      tile.button.replaceChildren(img);
    } catch { unavailable(); }
    finally {
      clearTimeout(timeout);
      tile.request = null;
      schedule();
    }
  }
  function schedule() {
    if (!frame && listing && box.hidden && !document.hidden) frame = requestAnimationFrame(layout);
  }
  function layout() {
    frame = null;
    if (!listing || !box.hidden || document.hidden || !tiles.clientWidth) return;
    const oldFirst = stride ? Math.floor(tiles.scrollTop/stride)*columns : 0;
    const previous = stride;
    columns = tiles.clientWidth >= 500 ? 5 : 3;
    stride = (tiles.clientWidth+gap)/columns;
    grid.style.height = Math.max(0,Math.ceil(ids.length/columns)*stride-gap)+'px';
    if (previous && stride !== previous) tiles.scrollTop = Math.floor(oldFirst/columns)*stride;
    const top = Math.max(0,tiles.scrollTop), bottom = top+tiles.clientHeight;
    const first = Math.max(0,Math.floor((top+gap)/stride))*columns;
    const end = Math.min(ids.length, Math.ceil(bottom/stride)*columns);
    visible.forEach((tile,i)=>{ if (i<first || i>=end) dispose(i,tile); });
    let requests = Array.from(visible.values()).filter(tile=>tile.request).length;
    for (let i=first;i<end;i++) {
      if (!visible.has(i)) {
        const button = element('button','');
        button.setAttribute('aria-label',tr('باز کردن مورد ')+number(i+1));
        if(details.get(ids[i])?.video){
          button.classList.add('videoTile');
          button.setAttribute('aria-label',tr('ویدیو ')+number(i+1));
        }
        button.onclick = ()=>open(i);
        grid.append(button);
        visible.set(i,{button});
      }
      const tile = visible.get(i), style = tile.button.style;
      style.top = Math.floor(i/columns)*stride+'px';
      style.right = (i%columns)*stride+'px';
      style.width = style.height = stride-gap+'px';
      if (!scrolling && !tile.started && requests<3) {
        tile.started = true;
        requests++;
        thumbnail(i,tile);
      }
    }
    if (bottom >= grid.offsetHeight - stride) nextPage();
  }
  function closeFile() {
    clearTimeout(trashPoll);trash.hidden=true;trash.onclick=null;
    pendingIndicators.get(box)?.();
    if (viewer) {
      viewer.abort();
      viewer = null;
    }
    panel.querySelector(".photoLight")?.remove();
    box.replaceChildren();
    box.hidden = true;
    tiles.hidden = $('reloadMedia').hidden = false;
    panel.classList.remove('viewing');
    $('mediaTitle').textContent = tr('گالری');
    tiles.scrollTop = scrollPosition;
    status();
    schedule();
  }
  function leave() {
    pendingIndicators.get(progress)?.();
    if (listing) listing.abort();
    listing = null;
    clearTimeout(scrolling);
    scrolling = null;
    cancelAnimationFrame(frame);
    frame = 0;
    clearTiles();
    ids.length = 0;details.clear();
    scrollPosition = stride = 0;
    complete = reading = failed = false;
    closeFile();
    grid.style.height = '0px';
    panel.hidden = true;
    document.querySelector('main').removeAttribute('aria-hidden');
  }
  function showLibrary() {
    leave();
    if (!session?.key) return;
    listing = new AbortController();
    panel.hidden = false;
    $('leave').focus({preventScroll:true});
    document.querySelector('main').setAttribute('aria-hidden','true');
    nextPage();
  }
  async function open(index) {
    if (viewer || !listing) return;
    const controller = viewer = new AbortController();
    const done=localWait(box);
    const id=ids[index],info=details.get(id);
    trash.disabled=false;trash.hidden=!info?.trash;trash.onclick=()=>remove(id,controller);
    const preview=visible.get(index)?.url;
    let poster;
    if(info?.video&&preview){
      poster=preview;visible.get(index).url=null;
      controller.signal.addEventListener('abort',()=>URL.revokeObjectURL(poster));
    }
    scrollPosition = tiles.scrollTop;
    clearTiles();
    tiles.hidden = $('reloadMedia').hidden = hint.hidden = true;
    panel.classList.add('viewing');
    box.hidden = false;
    $('mediaTitle').textContent = tr('مورد ')+number(index+1);
    progress.textContent = '';
    box.textContent = tr('در حال دریافت فایل…');
    if(poster){
      const img=new Image();img.src=poster;img.className='loadingPoster';img.alt='';
      box.prepend(img);
    }
    try {
      const blob = await (await media('/media?id='+encodeURIComponent(ids[index]),controller)).blob();
      if (controller.signal.aborted) return;
      const video = blob.type.startsWith('video/');
      const file = document.createElement(video?'video':'img');
      const original = URL.createObjectURL(blob);
      const stage = element('div','','stage');
      const save = element('a',tr('دانلود فایل اصلی'),'primary');
      save.prepend(icon('saveIcon'));
      save.href = original;
      const name = 'JX-'+(index+1);
      save.download = name+'.'+(blob.type.split('/')[1]||'bin').replace('quicktime','mov');
      $('mediaTitle').textContent = (video?tr('ویدیو '):tr('عکس '))+number(index+1);
      progress.textContent = blob.size < 1048576 ? number(Math.ceil(blob.size/1024))+tr(' کیلوبایت') :
        (blob.size/1048576).toLocaleString(locale,{maximumFractionDigits:1})+tr(' مگابایت');
      if (video){
        file.controls=file.playsInline=true;
        file.preload='metadata';
        if(poster)file.poster=poster;
        else media('/media?thumb=1&id='+encodeURIComponent(id),controller).then(r=>r.blob()).then(b=>{
          if(controller.signal.aborted)return;
          file.poster=URL.createObjectURL(b);
          controller.signal.addEventListener('abort',()=>URL.revokeObjectURL(file.poster));
        }).catch(()=>{});
      }
      else {
        file.alt = $('mediaTitle').textContent;
        file.onload = () => {
          if (!controller.signal.aborted) editor(file,stage,save,name,controller.signal);
        };
      }
      file.onerror = () => {
        if (!controller.signal.aborted) stage.textContent = tr('پیش‌نمایش این فرمت ممکن نیست.');
      };
      controller.signal.addEventListener('abort',()=>{
        if (video) file.pause();
        URL.revokeObjectURL(original);
      });
      stage.append(file);
      box.replaceChildren(stage,save);
      file.src = original;
    } catch {
      if (!controller.signal.aborted) box.textContent = tr('فایل در دسترس نیست. اشتراک را بررسی کن.');
    } finally { done(); }
  }

  function editor(img,stage,save,name,signal) {
    // Reuse the decoded photo. A tiny local colour sample is enough for
    // ambient light. Never request, store or decode a second full image.
    const light=document.createElement('canvas');
    light.width=42;light.height=60;
    light.className='photoLight';
    light.setAttribute('aria-hidden','true');
    const ctx=light.getContext('2d');
    if(ctx){
      ctx.drawImage(img,0,0,42,60);
      panel.prepend(light);
      signal.addEventListener('abort',()=>light.remove(),{once:true});
    }
    let zoom=1, x=0, y=0, turns=0, mirror=false, edited, revision=0;
    const tools = element('div','','tools');
    const copy = element('a','','primary');
    const message = element('small','','editStatus');
    copy.download = name+'-edit.png';
    copy.hidden = true;
    save.before(tools,message,copy);
    stage.classList.add('zoomable');
    img.draggable = false;
    function control(title,symbol,action) {
      const button = element('button','');
      button.setAttribute('aria-label',title);
      button.append(icon(symbol));
      button.onclick = action;
      tools.append(button);
      return button;
    }
    const minus = control(tr('کوچک‌نمایی'),'zoomOut',()=>scale(zoom/1.5));
    const plus = control(tr('بزرگ‌نمایی'),'zoomIn',()=>scale(zoom*1.5));
    control(tr('چرخش ۹۰ درجه'),'rotateIcon',()=>{ turns = (turns+1)%4; change(); });
    control(tr('قرینهٔ افقی'),'flipIcon',()=>{ mirror = !mirror; change(); });
    const undo = control(tr('بازنشانی تصویر'),'refresh',()=>{ turns=0; mirror=false; change(); });
    if(window.ClipboardItem&&navigator.clipboard?.write)control(tr('کپی تصویر'),'copy',async()=>{
      try{
        const png=new Promise((resolve,reject)=>{
          const canvas=document.createElement('canvas');
          const ratio=Math.min(1,2048/Math.max(img.naturalWidth,img.naturalHeight));
          canvas.width=Math.max(1,Math.round(img.naturalWidth*ratio));
          canvas.height=Math.max(1,Math.round(img.naturalHeight*ratio));
          canvas.getContext('2d').drawImage(img,0,0,canvas.width,canvas.height);
          canvas.toBlob(b=>b?resolve(b):reject(),'image/png');
        });
        await navigator.clipboard.write([new ClipboardItem({'image/png':png})]);
        message.textContent=tr('تصویر کپی شد.');
      }catch{message.textContent=tr('کپی تصویر ممکن نشد.');}
    });
    function draw() {
      const w = stage.clientWidth, h = stage.clientHeight;
      const width = turns%2 ? img.naturalHeight : img.naturalWidth;
      const height = turns%2 ? img.naturalWidth : img.naturalHeight;
      const fit = Math.min(w/width,h/height);
      const dx = Math.max(0,(width*fit*zoom-w)/2), dy = Math.max(0,(height*fit*zoom-h)/2);
      x = Math.min(dx,Math.max(-dx,x));
      y = Math.min(dy,Math.max(-dy,y));
      img.style.width = img.naturalWidth*fit+'px';
      img.style.height = img.naturalHeight*fit+'px';
      img.style.transform = 'translate('+x+'px,'+y+'px) scale('+zoom+') scaleX('+(mirror?-1:1)+') rotate('+turns*90+'deg)';
      minus.disabled = zoom<=1;
      plus.disabled = zoom>=5;
      undo.disabled = !turns && !mirror && zoom===1;
    }
    function scale(value,px=0,py=0) {
      const next = Math.min(5,Math.max(1,value));
      x = px-(px-x)*next/zoom;
      y = py-(py-y)*next/zoom;
      zoom = next;
      draw();
    }
    const size = new ResizeObserver(draw);
    size.observe(stage);
    draw();
    // Bound the extra canvas on older iPhones. Never upload an edited copy.
    function releaseCopy() {
      if (edited) URL.revokeObjectURL(edited);
      edited = null;
      copy.removeAttribute('href');
      copy.hidden = true;
    }
    signal.addEventListener('abort',()=>{size.disconnect(); releaseCopy();});
    function change() {
      scale(1);
      const current = ++revision;
      releaseCopy();
      message.textContent = '';
      if (!turns && !mirror) return;
      const canvas = document.createElement('canvas');
      const ratio = Math.min(1,2048/Math.max(img.naturalWidth,img.naturalHeight));
      const w = Math.max(1,Math.round(img.naturalWidth*ratio));
      const h = Math.max(1,Math.round(img.naturalHeight*ratio));
      canvas.width = turns%2?h:w;
      canvas.height = turns%2?w:h;
      message.textContent = tr('در حال آماده‌سازی نسخهٔ ویرایش‌شده…');
      const finish = blob => {
        canvas.width = canvas.height = 1;
        if (signal.aborted || current !== revision) return;
        if (!blob) { message.textContent = tr('ذخیرهٔ ویرایش ممکن نشد.'); return; }
        copy.href = edited = URL.createObjectURL(blob);
        copy.replaceChildren(icon('saveIcon'),tr('دانلود نسخهٔ ویرایش‌شده'));
        copy.hidden = false;
        message.textContent = tr('عکس ثابت PNG · ')+number(turns%2?h:w)+' × '+number(turns%2?w:h);
      };
      try {
        const ctx = canvas.getContext('2d');
        ctx.translate(canvas.width/2,canvas.height/2);
        ctx.scale(mirror?-1:1,1);
        ctx.rotate(turns*Math.PI/2);
        ctx.drawImage(img,-w/2,-h/2,w,h);
        canvas.toBlob(finish,'image/png');
      } catch { finish(null); }
    }

    const pointers = new Map();
    let distance, tap, lastTap=0;
    function separation() {
      const [a,b] = pointers.values();
      return Math.hypot(a.x-b.x,a.y-b.y);
    }
    stage.onpointerdown = e=>{
      if (pointers.size>=2) return;
      stage.setPointerCapture(e.pointerId);
      pointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
      tap = pointers.size===1 ? {x:e.clientX,y:e.clientY,time:Date.now()} : null;
      if (!tap) distance = separation();
    };
    stage.onpointermove = e=>{
      const prev = pointers.get(e.pointerId);
      if (!prev) return;
      pointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
      if (tap && Math.hypot(e.clientX-tap.x,e.clientY-tap.y)>8) tap=null;
      if (pointers.size===2) {
        const [a,b] = pointers.values(), rect=stage.getBoundingClientRect();
        const d = separation();
        if (distance) scale(zoom*d/distance,(a.x+b.x-rect.left-rect.right)/2,(a.y+b.y-rect.top-rect.bottom)/2);
        distance = d;
      } else {
        x+=e.clientX-prev.x;
        y+=e.clientY-prev.y;
        draw();
      }
    };
    stage.onpointerup = stage.onpointercancel = e=>{
      if (!pointers.delete(e.pointerId)) return;
      const now = Date.now();
      if (tap && e.type==='pointerup' && now-tap.time<300) {
        if (now-lastTap<310) {
          const rect=stage.getBoundingClientRect();
          scale(zoom>1 ? 1:2.5,e.clientX-rect.left-rect.width/2,e.clientY-rect.top-rect.height/2);
          lastTap=0;
        } else lastTap=now;
      }
      tap=null;
    };
  }
  $('photos').onclick = $('reloadMedia').onclick = showLibrary;
  $('leave').onclick = ()=>box.hidden?leave():closeFile();
  tiles.addEventListener('scroll',()=>{
    // Drop old images immediately, but skip downloads for rows flung past.
    clearTimeout(scrolling);
    scrolling = setTimeout(()=>{ scrolling=null; schedule(); },80);
    schedule();
  },{passive:true});
  new ResizeObserver(schedule).observe(tiles);
  document.addEventListener('visibilitychange',()=>document.hidden?clearTiles():schedule());
  document.addEventListener('keydown',e=>{
    if (e.key==='Escape' && !panel.hidden) $('leave').click();
  });
  let finger;
  tiles.ontouchstart=e=>{finger=e.touches.length===1?e.touches[0]:null;};
  tiles.ontouchend=e=>{
    const end=e.changedTouches[0];
    if(finger && end.clientX-finger.clientX>90 && Math.abs(finger.clientY-end.clientY)<40) leave();
    finger=null;
  };
  return {showLibrary,leave};
}
