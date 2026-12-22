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
  let modelDue=0,modelOwner;
  window.resetDevice=()=>{
    modelOwner=null;modelDue=0;
    $('deviceName').textContent=tr('گوشی اندروید');
  };
  async function syncModel(){
    if(!session?.key || (modelOwner===session && Date.now()<modelDue))return;
    modelOwner=session;
    modelDue=Date.now()+15000;
    try{
      const data=await api('/device');
      if(data.model){
        $('deviceName').textContent=data.model;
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
    if(d.model)$('deviceName').textContent=d.model;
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
  const sliders=[tr('رسانه'),tr('زنگ'),tr('اعلان‌ها')].map((name,stream)=>{
    const label=element('label',name), input=document.createElement('input'), amount=element('span','');
    input.type='range';input.min=0;input.setAttribute('aria-label',name);
    input.oninput=()=>{
      amount.textContent=digits(+input.value);
      input.style.setProperty('--level',100*input.value/Math.max(1,input.max)+'%');
    };
    input.onchange=()=>change({command:'volume',stream,value:+input.value});
    label.append(input,amount);$('levels').append(label);
    return input;
  });
  const modes=Array.from($('ringer').children);
  modes.forEach((button,value)=>button.onclick=()=>change({command:'mode',value}));
  $('locate').onclick=()=>change({command:playing?'stop':'find'});
  function showAudio(d,feedback){
    $('mix').hidden=!d.volumes;
    if(!d.volumes){$('soundInfo').textContent=tr('کنترل صدا را در تنظیمات اندروید روشن کن.');return;}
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
      input.parentElement.firstChild.data=name;
      input.setAttribute('aria-label',name);
      if(!feedback && input.matches(':active'))return;
      input.max=max;input.value=value;input.oninput();
    });
  }
  async function change(body){
    if(changing)return;
    const epoch=generation;
    changing=true;
    const buttons=[...modes,...sliders,$('locate')];
    buttons.forEach(b=>b.disabled=true);
    try{showAudio(await api('/audio',body),true);}
    catch{if(epoch===generation)$('soundInfo').textContent=tr('نتیجه نامشخص است. وضعیت گوشی را بررسی کن.');}
    finally{changing=false;buttons.forEach(b=>b.disabled=false);}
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
        if(!changing){const d=await api('/audio');if(!changing)showAudio(d,false);}
      }
    }catch{if(epoch===generation)status.textContent=required();}
    finally{if(epoch===generation)loading=false;}
  };
  let start;
  panel.addEventListener('touchstart',e=>{start=e.target.closest('input,button')?null:e.touches[0];},{passive:true});
  panel.addEventListener('touchend',e=>{
    const t=e.changedTouches[0];
    if(start&&t&&t.clientX-start.clientX>90&&Math.abs(start.clientY-t.clientY)<40)home();
    start=null;
  },{passive:true});
})();
