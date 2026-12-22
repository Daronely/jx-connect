'use strict';
(()=>{
  const panel=$('accessPanel'), status=$('panelStatus');
  const required=()=>tr('نسخهٔ ۰٫۱۲ اندروید و تأیید ذخیرهٔ این آیفون لازم است.');
  const digits=n=>n.toLocaleString(locale,{maximumFractionDigits:1});
  const time=n=>new Date(n).toLocaleString(locale,{month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'});
  const gb=n=>digits(n/1073741824)+tr(' گیگابایت');
  let active, generation=0, loading=false, changing=false, lastRows='', playing=false;
  async function api(route,body){
    const phone=session;
    if(!phone?.key)throw Error();
    const epoch=generation, request=new AbortController();
    const timer=setTimeout(()=>request.abort(),8000);
    try{
      const response=await fetch(new URL(route,phone.url),{method:body?'POST':'GET',
        headers:{Authorization:'Bearer '+phone.key},body:body?JSON.stringify(body):undefined,
        signal:request.signal,credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer'});
      if(!response.ok)throw Error();
      const data=await response.json();
      if(phone!==session || epoch!==generation || !data.status)throw Error();
      return data;
    }finally{clearTimeout(timer);}
  }
  window.closePhonePanel=()=>{
    generation++;
    cancelVolumeDrag();
    active=null;loading=false;changing=false;lastRows='';
    if(!panel.hidden)$('hub').hidden=false;
    panel.hidden=true;
    for(const id of ['alertsList','callHistory','stats','historyState','model','panelStatus'])$(id).replaceChildren();
    $('phonePanel').hidden=$('mix').hidden=true;
  };
  function open(name){
    window.closePhonePanel();
    active=name;
    $('hub').hidden=true;panel.hidden=false;panel.scrollTop=0;
    $('panelTitle').textContent=name==='device'?tr('گوشی اندروید'):tr('اعلان‌ها');
    status.textContent=tr('در حال دریافت…');
    window.syncPhone();
  }
  // Fit the real name in the available column. Reserve the second line only
  // when a single line would be too small to read.
  const title=$('deviceName'), measure=document.createElement('canvas').getContext('2d');
  function fitName(){
    const width=title.clientWidth;
    if(!width || !measure)return;
    const style=getComputedStyle(title);
    measure.font=style.fontWeight+' 24px '+style.fontFamily;
    const size=24*(width-3)/Math.max(1,measure.measureText(title.textContent).width);
    const oneLine=Math.min(Math.floor(size*2)/2,width>220?24:21);
    title.style.fontSize=(oneLine>=13.5?oneLine:Math.min(16,Math.max(14,Math.floor(size*1.4))))+'px';
  }
  new ResizeObserver(fitName).observe($('device'));
  document.fonts.ready.then(fitName);
  let modelDue=0,modelOwner,model='';
  function setModel(value){
    model=value;
    title.textContent=model || tr('گوشی اندروید');
    fitName();
  }
  window.localizeModel=()=>setModel(model);
  window.resetDevice=()=>{
    modelOwner=null;modelDue=0;
    setModel('');
  };
  async function syncModel(){
    if(!session?.key || (modelOwner===session && Date.now()<modelDue))return;
    modelOwner=session;
    modelDue=Date.now()+15000;
    try{
      const data=await api('/device');
      if(data.model){
        setModel(data.model);
        modelDue=Date.now()+300000;
      }
    }catch{ /* Older or unapproved hosts keep the generic label. */ }
  }
  $('refreshPhone').onclick=async()=>{
    const button=$('refreshPhone');
    button.disabled=true;
    button.classList.add('busy');
    modelDue=0;
    await Promise.all([refresh(),new Promise(resolve=>setTimeout(resolve,550))]);
    button.disabled=false;
    button.classList.remove('busy');
  };
  $('device').onclick=()=>open('device');
  $('noticeApp').onclick=()=>open('notices');
  $('panelBack').onclick=home;
  $('panelSync').onclick=()=>window.syncPhone();
  function pair(label,value){
    const node=element('div','','metric');
    node.append(element('span',label),element('b',value));
    return node;
  }
  function showDevice(d){
    $('phonePanel').hidden=false;
    if(d.model && d.model!==model)setModel(d.model);
    $('model').textContent=d.model+' · Android '+d.android;
    $('percent').textContent=d.battery==null?'—':digits(d.battery)+tr('٪');
    $('power').value=d.battery||0;
    $('charging').textContent=d.charging?tr('در حال شارژ'):d.plugged?tr('متصل به برق'):tr('روی باتری');
    const heat=[tr('عادی'),tr('کمی گرم'),tr('متوسط'),tr('زیاد'),tr('بحرانی'),tr('اضطراری'),tr('خاموشی')];
    $('stats').replaceChildren(
      pair(tr('فضای خالی'),gb(d.free)+tr(' از ')+gb(d.total)),
      pair(tr('رم در دسترس'),gb(d.available)+tr(' از ')+gb(d.ram)),
      pair(tr('هسته‌های پردازنده'),digits(d.cores)),
      pair(tr('دمای باتری'),d.temperature==null?tr('نامشخص'):digits(d.temperature)+' °C'),
      pair(tr('دمای پردازنده'),d.cpu==null?tr('گزارش نمی‌شود'):digits(d.cpu)+' °C'),
      pair(tr('وضعیت حرارتی'),heat[d.heat]||tr('نامشخص')));
    status.textContent=tr('به‌روز شده در ')+new Date().toLocaleTimeString(locale);
  }
  // Keep the native range for keyboard and VoiceOver. The larger hit area
  // owns pointer drags, even when the finger leaves the track on iOS.
  let drag=null, audioRevision=0;
  function cancelVolumeDrag(){
    if(!drag)return;
    const {input,track,initial}=drag;
    drag=null;
    track.classList.remove('dragging');
    input.value=initial;
    input.oninput();
  }
  const sliders=[tr('رسانه'),tr('زنگ'),tr('اعلان‌ها')].map((name,stream)=>{
    const label=element('label',name), input=document.createElement('input'), amount=element('span','');
    input.type='range';input.min=0;input.setAttribute('aria-label',name);
    input.oninput=()=>{
      amount.textContent=digits(+input.value);
      input.style.setProperty('--level',100*input.value/Math.max(1,input.max)+'%');
    };
    input.onchange=()=>change({command:'volume',stream,value:+input.value});
    const track=element('span','','volumeTrack');
    input.dir='ltr';
    track.append(input);
    function move(e){
      if(drag?.track!==track || drag.id!==e.pointerId)return;
      const {left,width}=drag.rect;
      const fraction=(e.clientX-left-15)/Math.max(1,width-30);
      input.value=Math.round(Math.min(1,Math.max(0,fraction))*input.max);
      input.oninput();
    }
    track.onpointerdown=e=>{
      if(!e.isPrimary || e.button!==0 || drag || input.disabled)return;
      e.preventDefault();
      track.setPointerCapture(e.pointerId);
      drag={input,track,initial:input.value,id:e.pointerId,rect:track.getBoundingClientRect()};
      track.classList.add('dragging');
      move(e);
    };
    track.onpointermove=move;
    track.onpointerup=e=>{
      if(drag?.track!==track || drag.id!==e.pointerId)return;
      move(e);
      const changed=input.value!==drag.initial;
      track.classList.remove('dragging');
      drag=null;
      if(changed)input.onchange();
    };
    track.onlostpointercapture=track.onpointercancel=e=>{
      if(drag?.track===track && drag.id===e.pointerId)cancelVolumeDrag();
    };
    label.append(track,amount);$('levels').append(label);
    return input;
  });
  const modes=Array.from($('ringer').children);
  modes.forEach((button,value)=>button.onclick=()=>change({command:'mode',value}));
  $('locate').onclick=()=>change({command:playing?'stop':'find'});
  function showAudio(d,feedback){
    $('mix').hidden=!d.volumes;
    if(!d.volumes){cancelVolumeDrag();$('soundInfo').textContent=tr('کنترل صدا را در تنظیمات اندروید روشن کن.');return;}
    if(feedback || !$('soundInfo').dataset.error){
      $('soundInfo').textContent=d.status==='ok'?tr('زنگ پیدا کردن گوشی پس از ۱۵ ثانیه قطع می‌شود.'):tr('تغییر تأیید نشد. محدودیت صدا و «مزاحم نشوید» را بررسی کن.');
      $('soundInfo').dataset.error=d.status==='ok'?'':'1';
    }
    playing=d.playing;
    $('locate').textContent=playing?tr('قطع زنگ'):tr('پخش زنگ روی اندروید');
    modes.forEach((b,i)=>b.setAttribute('aria-pressed',String(i===d.mode)));
    d.volumes.forEach(({max,value},i)=>{
      const input=sliders[i];
      const name=tr(['رسانه','زنگ','اعلان‌ها'][i]);
      input.closest('label').firstChild.data=name;
      input.setAttribute('aria-label',name);
      if(drag?.input===input || (!feedback && input.matches(':active')))return;
      input.max=max;input.value=value;input.oninput();
    });
  }
  async function change(body){
    if(changing)return;
    const epoch=generation;
    changing=true;
    const revision=++audioRevision;
    const buttons=[...modes,...sliders,$('locate')];
    buttons.forEach(b=>b.disabled=true);
    try{showAudio(await api('/audio',body),true);}
    catch{if(epoch===generation)$('soundInfo').textContent=tr('نتیجه نامشخص است. وضعیت گوشی را بررسی کن.');}
    finally{if(revision===audioRevision){changing=false;buttons.forEach(b=>b.disabled=false);}}
  }
  window.fetchHistory=async()=>{
    const epoch=generation;
    try{
      const d=await api('/history');
      if($('callsPage').hidden)return;
      $('historyState').textContent=d.status==='off'?tr('اجازهٔ تماس‌های اخیر را در اندروید فعال کن.'):d.rows?.length?'':tr('تماسی ثبت نشده است.');
      const kinds=['',tr('ورودی'),tr('خروجی'),tr('از دست رفته'),tr('پیام صوتی'),tr('ردشده'),tr('مسدود'),tr('پاسخ در دستگاه دیگر')];
      $('callHistory').replaceChildren(...(d.rows||[]).map(r=>{
        const item=element('div','','callItem');
        const seconds=Math.max(0,Math.floor(r.duration||0));
        const duration=[seconds>=60?digits(Math.floor(seconds/60))+' '+tr('دقیقه'):'',
          seconds%60?digits(seconds%60)+' '+tr('ثانیه'):''].filter(Boolean).join(' ');
        const direction=r.type===1?'incoming':r.type===2?'outgoing':'other';
        item.classList.add(direction);
        item.dir=document.documentElement.dir;
        const arrow=element('i', '');
        const path=direction==='outgoing'?'M5 19 19 5M6 5h13v13':direction==='incoming'?'M19 5 5 19M5 6v13h13':
          r.type===3?'M4 5l8 9 8-9M4 12V5h7':'M5 12h14';
        arrow.innerHTML='<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="'+path+'"/></svg>';
        arrow.setAttribute('aria-hidden','true');
        item.append(arrow,element('b',r.name||r.number||tr('ناشناس')),element('small',time(r.date)),
          element('span',[kinds[r.type]||tr('تماس'),duration].filter(Boolean).join(' · ')));
        if(r.type===3)item.classList.add('missed');
        return item;
      }));
    }catch{if(generation===epoch)$('historyState').textContent=required();}
  };
  async function act(row,action,button){
    const text=action==='reply'?prompt(tr('پاسخ به ')+(row.title||row.app))?.trim():'';
    if(action==='reply'&&!text)return;
    if(text.length>420){status.textContent=tr('حداکثر ۴۲۰ نویسه مجاز است.');return;}
    if(!confirm(action==='reply'?tr('پاسخ به ')+row.app+tr(' ارسال شود؟'):action==='read'?tr('پیام در برنامه خوانده شود؟'):tr('این اعلان از اندروید هم پاک شود؟')))return;
    button.disabled=true;
    const epoch=generation;
    try{
      const d=await api('/notice-action',{id:row.id,action,text});
      if(d.status!=='submitted')throw Error();
      button.textContent=tr('درخواست ثبت شد');
    }catch{if(epoch===generation)button.textContent=tr('نتیجه تأیید نشد');}
  }
  function notices(d){
    status.textContent=d.status==='off'?tr('در تنظیمات اندروید اجازهٔ اعلان را بده و برنامه‌ها را انتخاب کن.'):
      d.rows.length?digits(d.rows.length)+tr(' اعلان فعال'):tr('اعلان فعالی از برنامه‌های انتخابی نیست.');
    const content=JSON.stringify(d.rows);
    if(lastRows===content)return;
    lastRows=content;
    $('alertsList').replaceChildren(...(d.rows||[]).map(row=>{
      const card=element('div','','glass alertItem');
      card.dir=document.documentElement.dir;
      const head=pair(row.app,time(row.date));
      head.dir=card.dir;
      head.prepend(avatar(row.app||'?'));
      card.append(head);
      if(row.title)card.append(element('b',row.title));
      if(row.body)card.append(element('p',row.body));
      for(const [key,label] of [['reply',tr('پاسخ')],['read',tr('خوانده شد')],['clear',tr('پاک کردن')]]){
        if(!row[key])continue;
        const b=element('button',label);
        b.onclick=()=>act(row,key,b);card.append(b);
      }
      return card;
    }));
  }
  window.syncPhone=async()=>{
    if(loading || document.hidden)return;
    if(!$('callsPage').hidden)return window.fetchHistory();
    if(!active){ if (!$('hub').hidden && inbox.classList.contains('home')) await syncModel(); return; }
    const epoch=generation;
    loading=true;
    try{
      if(active==='notices')notices(await api('/notices'));
      else {
        showDevice(await api('/device'));
        if(!changing){
          const revision=audioRevision, d=await api('/audio');
          if(!changing && revision===audioRevision)showAudio(d,false);
        }
      }
    }catch{if(epoch===generation)status.textContent=required();}
    finally{if(epoch===generation)loading=false;}
  };
  let start;
  panel.addEventListener('touchstart',e=>{start=e.touches.length!==1 || e.target.closest('input,button,#levels')?null:e.touches[0];},{passive:true});
  panel.addEventListener('touchcancel',()=>{start=null;});
  panel.addEventListener('touchend',e=>{
    const t=e.changedTouches[0];
    if(start&&t&&t.clientX-start.clientX>90&&Math.abs(start.clientY-t.clientY)<40)home();
    start=null;
  },{passive:true});
})();
