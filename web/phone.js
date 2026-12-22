'use strict';
(()=>{
  const panel=$('accessPanel'), status=$('panelStatus');
  const required='نسخهٔ ۰٫۱۲ اندروید و تأیید ذخیرهٔ این آیفون لازم است.';
  const digits=n=>n.toLocaleString('fa-IR',{maximumFractionDigits:1});
  const time=n=>new Date(n).toLocaleString('fa-IR',{month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'});
  const gb=n=>digits(n/1073741824)+' گیگابایت';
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
    $('panelTitle').textContent=name==='device'?'گوشی اندروید':'اعلان‌ها';
    status.textContent='در حال دریافت…';
    window.syncPhone();
  }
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
    $('model').textContent=d.model+' · Android '+d.android;
    $('percent').textContent=d.battery==null?'—':digits(d.battery)+'٪';
    $('power').value=d.battery||0;
    $('charging').textContent=d.charging?'در حال شارژ':d.plugged?'متصل به برق':'روی باتری';
    const heat=['عادی','کمی گرم','متوسط','زیاد','بحرانی','اضطراری','خاموشی'];
    $('stats').replaceChildren(
      pair('فضای خالی',gb(d.free)+' از '+gb(d.total)),
      pair('رم در دسترس',gb(d.available)+' از '+gb(d.ram)),
      pair('هسته‌های پردازنده',digits(d.cores)),
      pair('دمای باتری',d.temperature==null?'نامشخص':digits(d.temperature)+' °C'),
      pair('دمای پردازنده',d.cpu==null?'گزارش نمی‌شود':digits(d.cpu)+' °C'),
      pair('وضعیت حرارتی',heat[d.heat]||'نامشخص'));
    status.textContent='به‌روز شده در '+new Date().toLocaleTimeString('fa-IR');
  }
  const sliders=['رسانه','زنگ','اعلان‌ها'].map((name,stream)=>{
    const label=element('label',name), input=document.createElement('input'), amount=element('span','');
    input.type='range';input.min=0;input.setAttribute('aria-label',name);
    input.oninput=()=>amount.textContent=digits(+input.value);
    input.onchange=()=>change({command:'volume',stream,value:+input.value});
    label.append(input,amount);$('levels').append(label);
    return input;
  });
  const modes=Array.from($('ringer').children);
  modes.forEach((button,value)=>button.onclick=()=>change({command:'mode',value}));
  $('locate').onclick=()=>change({command:playing?'stop':'find'});
  function showAudio(d,feedback){
    $('mix').hidden=!d.volumes;
    if(!d.volumes){$('soundInfo').textContent='کنترل صدا را در تنظیمات اندروید روشن کن.';return;}
    if(feedback || !$('soundInfo').dataset.error){
      $('soundInfo').textContent=d.status==='ok'?'زنگ پیدا کردن گوشی پس از ۱۵ ثانیه قطع می‌شود.':'تغییر تأیید نشد. محدودیت صدا و «مزاحم نشوید» را بررسی کن.';
      $('soundInfo').dataset.error=d.status==='ok'?'':'1';
    }
    playing=d.playing;
    $('locate').textContent=playing?'قطع زنگ':'پخش زنگ روی اندروید';
    modes.forEach((b,i)=>b.setAttribute('aria-pressed',String(i===d.mode)));
    d.volumes.forEach(({max,value},i)=>{
      const input=sliders[i];
      if(!feedback && input===document.activeElement)return;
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
    catch{if(epoch===generation)$('soundInfo').textContent='نتیجه نامشخص است. وضعیت گوشی را بررسی کن.';}
    finally{changing=false;buttons.forEach(b=>b.disabled=false);}
  }
  window.fetchHistory=async()=>{
    const epoch=generation;
    try{
      const d=await api('/history');
      if($('callsPage').hidden)return;
      $('historyState').textContent=d.status==='off'?'اجازهٔ تماس‌های اخیر را در اندروید فعال کن.':d.rows?.length?'':'تماسی ثبت نشده است.';
      const kinds=['','ورودی','خروجی','از دست رفته','پیام صوتی','ردشده','مسدود','پاسخ در دستگاه دیگر'];
      $('callHistory').replaceChildren(...(d.rows||[]).map(r=>{
        const item=element('div','','callItem');
        item.append(element('b',r.name||r.number||'ناشناس'),element('small',time(r.date)),
          element('span',(kinds[r.type]||'تماس')+(r.duration?' · '+digits(r.duration)+' ثانیه':'')));
        if(r.type===3)item.classList.add('missed');
        return item;
      }));
    }catch{if(generation===epoch)$('historyState').textContent=required;}
  };
  async function act(row,action,button){
    const text=action==='reply'?prompt('پاسخ به '+(row.title||row.app))?.trim():'';
    if(action==='reply'&&!text)return;
    if(text.length>420){status.textContent='حداکثر ۴۲۰ نویسه مجاز است.';return;}
    if(!confirm(action==='reply'?'پاسخ به '+row.app+' ارسال شود؟':action==='read'?'پیام در برنامه خوانده شود؟':'این اعلان از اندروید هم پاک شود؟'))return;
    button.disabled=true;
    const epoch=generation;
    try{
      const d=await api('/notice-action',{id:row.id,action,text});
      if(d.status!=='submitted')throw Error();
      button.textContent='درخواست ثبت شد';
    }catch{if(epoch===generation)button.textContent='نتیجه تأیید نشد';}
  }
  function notices(d){
    status.textContent=d.status==='off'?'در تنظیمات اندروید اجازهٔ اعلان را بده و برنامه‌ها را انتخاب کن.':
      d.rows.length?digits(d.rows.length)+' اعلان فعال':'اعلان فعالی از برنامه‌های انتخابی نیست.';
    const content=JSON.stringify(d.rows);
    if(lastRows===content)return;
    lastRows=content;
    $('alertsList').replaceChildren(...(d.rows||[]).map(row=>{
      const card=element('div','','glass alertItem');
      card.append(pair(row.app,time(row.date)),element('b',row.title),element('p',row.body));
      for(const [key,label] of [['reply','پاسخ'],['read','خوانده شد'],['clear','پاک کردن']]){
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
    if(!active)return;
    const epoch=generation;
    loading=true;
    try{
      if(active==='notices')notices(await api('/notices'));
      else {
        showDevice(await api('/device'));
        if(!changing){const d=await api('/audio');if(!changing)showAudio(d,false);}
      }
    }catch{if(epoch===generation)status.textContent=required;}
    finally{if(epoch===generation)loading=false;}
  };
  let start;
  panel.addEventListener('touchstart',e=>{start=e.target.closest('input,button')?null:e.touches[0];},{passive:true});
  panel.addEventListener('touchend',e=>{
    const t=e.changedTouches[0];
    if(start&&t&&start.clientX-t.clientX>90&&Math.abs(start.clientY-t.clientY)<40)home();
    start=null;
  },{passive:true});
})();
