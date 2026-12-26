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
    const timer=setTimeout(()=>request.abort(),body?.op==='browse'||route==='/notices'?15000:8000);
    try{
      const response=await fetch(new URL(route,phone.url),{method:body?'POST':'GET',
        headers:{Authorization:'Bearer '+phone.key},body:body?JSON.stringify(body):undefined,
        signal:request.signal,credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer'});
      if(!response.ok)throw Object.assign(Error(),{status:response.status});
      const data=await response.json();
      if(phone!==session || epoch!==generation || !data.status)throw Error();
      return data;
    }finally{clearTimeout(timer);}
  }
  const mediaRows=new MutationObserver(records=>{
    for(const record of records)for(const node of record.removedNodes)for(const audio of node.querySelectorAll?.('audio')||[]){
      audio.pause();if(audio.dataset.url)URL.revokeObjectURL(audio.dataset.url);
    }
  });
  for(const key of ['folderRows','sharedFiles','clipFiles'])mediaRows.observe($(key),{childList:true});
  window.closePhonePanel=()=>{
    for(const id of ['panelTitle','panelStatus','historyState','bookState'])pendingIndicators.get($(id))?.();
    if(noteChanged&&!saving)saveText();
    clearCopied();
    clearTimeout(saveTimer);saving=false;waitingScreen=0;
    folderKey='';folderNames=[];folderRequest++;appending=false;queuedFolder=null;nextOffset=null;folderScroll=[];browsing=false;
    cancelScreenWait();closeBook();
    $('folderRows').removeAttribute('aria-busy');
    $('folderRows').replaceChildren();$('voiceLine').replaceChildren();
    $('linePicker').hidden=true;
    linesRevision++;historyRevision++;lastHistory='';
    $('folderPath').textContent='';
    $('folderUp').hidden=$('nextFolder').hidden=$('prevFolder').hidden=true;
    $('dialSubmit').disabled=false;
    $('filesPanel').hidden=$('notesPanel').hidden=$('directory').hidden=$('requestScreen').hidden=$('voiceLine').hidden=$('noteSend').hidden=true;
    generation++;
    stopPreview();endLens();
    $('suggestions').replaceChildren();
    $('clipValue').textContent=$('dialFeedback').textContent='';
    $('sharedTab').click();
    noteChanged=false;filesKey='';pendingTool=0;toolId++;
    for(const id of ['noteText','dialNumber','callSearch'])$(id).value='';
    for(const id of ['toolsInfo','noteState','clipFiles','sharedFiles','dialResult','callPeople'])$(id).replaceChildren();
    $('noteArea').hidden=$('remoteGrid').hidden=$('viewScreen').hidden=$('stopScreen').hidden=true;
    selectCallPage('recentsPane');
    resetAudio();
    active=null;loading=false;lastRows='';
    if(!panel.hidden)$('hub').hidden=false;
    panel.hidden=true;
    for(const id of ['alertsList','callHistory','stats','historyState','model','panelStatus'])$(id).replaceChildren();
    $('phonePanel').hidden=$('mix').hidden=true;
  };
  function open(name){
    window.closePhonePanel();
    active=name;
    $('hub').hidden=true;panel.hidden=false;panel.scrollTop=0;
    $('filesPanel').hidden=name!=='files';
    $('notesPanel').hidden=name!=='notes';
    $('panelTitle').textContent=tr({device:'گوشی اندروید',notices:'اعلان‌ها',files:'فایل‌ها',notes:'کلیپ‌بورد'}[name]);
    status.textContent=tr('در حال دریافت…');
    const done=localWait(status);
    window.syncPhone().finally(done);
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
  window.localizeModel=()=>{
    setModel(model);
    positionSelection(callTabs.findIndex(tab=>tab.getAttribute('aria-pressed')==='true'));
  };
  window.resetDevice=()=>{
    modelOwner=null;modelDue=0;
    setModel('');
    $('miniPower').hidden=true;
  };
  async function syncModel(){
    if(!session?.key || (modelOwner===session && Date.now()<modelDue))return;
    modelOwner=session;
    modelDue=Date.now()+15000;
    try{
      const data=await api('/device');
      drawBattery(data);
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
  function goBack(){
    if(active==='files'&&folderKey&&folderNames.length)browse('up');
    else home();
  }
  $('panelBack').onclick=goBack;
  $('panelSync').onclick=()=>active==='files'&&folderKey?browse('',0):window.syncPhone();
  function pair(label,value,icon){
    const node=element('div','','metric');
    const text=element('span',label);
    if(icon){
      // The icon stays on the physical left, even when the label is RTL.
      text.dir='ltr';
      text.replaceChildren(glyph(icon),element('bdi',label));
      node.dir='ltr';
    }
    node.append(text,element('b',value));
    return node;
  }
  function drawBattery(d){
    const charge=Math.min(100,Math.max(0,Number(d.battery)||0));
    $('miniPower').hidden=d.battery==null;
    $('miniPower').querySelector('span').textContent=digits(charge)+tr('٪');
    $('miniLevel').setAttribute('width',String(16*charge/100));
    $('batteryFill').setAttribute('width',String(86*charge/100));
    $('batteryFill').classList.toggle('low',charge<=20 && !d.charging);
    $('bolt').style.display=d.charging?'':'none';
  }
  function showDevice(d){
    drawBattery(d);
    $('phonePanel').hidden=false;
    if(d.model && d.model!==model)setModel(d.model);
    $('model').textContent=d.model+' · Android '+d.android;
    $('percent').textContent=d.battery==null?'—':digits(d.battery)+tr('٪');
    $('power').value=d.battery||0;
    $('charging').textContent=d.charging?tr('در حال شارژ'):d.plugged?tr('متصل به برق'):tr('روی باتری');
    const heat=[tr('عادی'),tr('کمی گرم'),tr('متوسط'),tr('زیاد'),tr('بحرانی'),tr('اضطراری'),tr('خاموشی')];
    $('stats').replaceChildren(
      pair(tr('فضای خالی'),gb(d.free)+tr(' از ')+gb(d.total),'disk'),
      pair(tr('رم در دسترس'),gb(d.available)+tr(' از ')+gb(d.ram),'memory'),
      pair(tr('هسته‌های پردازنده'),digits(d.cores),'chip'),
      pair(tr('دمای باتری'),d.temperature==null?tr('نامشخص'):digits(d.temperature)+' °C','heat'),
      pair(tr('دمای پردازنده'),d.cpu==null?tr('گزارش نمی‌شود'):digits(d.cpu)+' °C','heat'),
      pair(tr('وضعیت حرارتی'),heat[d.heat]||tr('نامشخص'),'thermal'));
    status.textContent=tr('به‌روز شده در ')+new Date().toLocaleTimeString(locale);
  }
  // Keep the native range for keyboard and VoiceOver. The larger hit area
  // owns pointer drags, even when the finger leaves the track on iOS.
  let drag=null, audioRevision=0;
  function resetAudio(){
    audioRevision++;
    cancelVolumeDrag();
    setAudioBusy(false);
    $('soundInfo').textContent='';
    delete $('soundInfo').dataset.error;
  }
  // Losing the app mid-gesture must not commit an unfinished change.
  document.addEventListener('visibilitychange',()=>{if(document.hidden)cancelVolumeDrag();});
  window.addEventListener('pagehide',cancelVolumeDrag);
  function cancelVolumeDrag(){
    if(!drag)return;
    const {input,track,initial}=drag;
    drag=null;
    track.classList.remove('dragging');
    input.value=initial;
    input.oninput();
  }
  const sliders=[tr('رسانه'),tr('زنگ'),tr('اعلان‌ها')].map((name,stream)=>{
    const label=element('label','','volumeRow'), input=document.createElement('input'), amount=element('span','','levelValue');
    label.dir=document.documentElement.dir;
    const track=element('span','','volumeTrack');
    track.dir='ltr';
    input.type='range';input.min=0;input.setAttribute('aria-label',name);
    input.oninput=()=>{
      amount.textContent=digits(+input.value);
      track.style.setProperty('--ratio',input.value/Math.max(1,input.max));
    };
    input.onkeydown=e=>{
      if(changing && /^(Arrow|Home|End|Page)/.test(e.key))e.preventDefault();
    };
    input.onchange=()=>change({command:'volume',stream,value:+input.value});
    input.dir='ltr';
    const fill=element('span','','levelFill');
    fill.setAttribute('aria-hidden','true');
    track.append(fill,input);
    function move(e){
      if(drag?.track!==track || drag.id!==e.pointerId)return;
      const {left,width}=drag.rect;
      const fraction=(e.clientX-left-15)/Math.max(1,width-30);
      input.value=Math.round(Math.min(1,Math.max(0,fraction))*input.max);
      input.oninput();
    }
    track.onpointerdown=e=>{
      if(!e.isPrimary || e.button!==0 || drag || changing || input.disabled)return;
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
    const caption=element('span',name,'streamLabel');
    caption.dir='ltr';
    caption.replaceChildren(glyph(['music','ringIcon','bellIcon'][stream]),element('bdi',name));
    label.replaceChildren(caption,track,amount);$('levels').append(label);
    return input;
  });
  const modes=Array.from($('ringer').children);
  modes.forEach((button,value)=>{
    const tick=glyph('tick');
    tick.classList.add('modeCheck');
    button.append(tick);
    button.onclick=()=>change({command:'mode',value});
  });
  $('locate').onclick=()=>change({command:playing?'stop':'find'});
  function setAudioBusy(busy){
    changing=busy;
    $('mix').setAttribute('aria-busy',String(busy));
    for(const control of [...modes,...sliders,$('locate')]){
      // Disabling the focused range drops keyboard and VoiceOver focus.
      const focusedRange=busy && control.matches('input:focus');
      control.disabled=busy && !focusedRange;
      if(focusedRange)control.setAttribute('aria-disabled','true');
      else control.removeAttribute('aria-disabled');
    }
  }
  function showAudio(d,feedback){
    const info=$('soundInfo');
    $('mix').hidden=!d.volumes;
    if(!d.volumes){
      cancelVolumeDrag();
      delete info.dataset.error;
      info.textContent=tr('کنترل صدا را در تنظیمات اندروید روشن کن.');
      return;
    }
    if(feedback || !info.dataset.error){
      const text=d.status==='ok'?tr('زنگ پیدا کردن گوشی پس از ۱۵ ثانیه قطع می‌شود.'):
        d.status==='wait'?tr('کمی صبر کن و دوباره تلاش کن.'):
        tr('تغییر تأیید نشد. محدودیت صدا و «مزاحم نشوید» را بررسی کن.');
      if(info.textContent!==text)info.textContent=text;
      info.dataset.error=d.status==='ok'?'':'1';
    }
    playing=d.playing;
    const locate=$('locate'), title=playing?tr('قطع زنگ'):tr('پخش زنگ روی اندروید');
    if(locate.textContent!==title || !locate.firstElementChild){
      locate.replaceChildren(glyph(playing?'stopIcon':'soundOn'),title);
      locate.classList.toggle('playing',playing);
    }
    modes.forEach((b,i)=>b.setAttribute('aria-pressed',String(i===d.mode)));
    d.volumes.forEach(({max,value},i)=>{
      const input=sliders[i];
      if(!input)return;
      const name=tr(['رسانه','زنگ','اعلان‌ها'][i]);
      const label=input.closest('label');
      label.dir=document.documentElement.dir;
      label.querySelector('.streamLabel bdi').textContent=name;
      input.setAttribute('aria-label',name);
      if(drag?.input===input || (!feedback && input.matches(':active')))return;
      input.max=max;input.value=value;input.oninput();
      input.dataset.confirmed=input.value;
    });
  }
  async function change(body){
    if(changing || active!=='device')return;
    const revision=++audioRevision;
    setAudioBusy(true);
    try{
      const result=await api('/audio',body);
      if(revision===audioRevision)showAudio(result,true);
    }catch{
      if(revision!==audioRevision)return;
      // An unconfirmed volume must not look like a successful change.
      const input=sliders[body.stream];
      if(input){input.value=input.dataset.confirmed;input.oninput();}
      $('soundInfo').textContent=tr('نتیجه نامشخص است. وضعیت گوشی را بررسی کن.');
    }finally{if(revision===audioRevision)setAudioBusy(false);}
  }
  // Calls never retry. A short-lived ticket binds the number to one confirmation.
  const callTabs=[...$('callTabs').children], number=$('dialNumber');
  const ascii=s=>s.replace(/[۰-۹٠-٩]/g,c=>String(c.charCodeAt(0)%16)).replace(/[ ()-]/g,'');
  let linesRevision=0,historyRevision=0,lastHistory='';
  function positionSelection(index){
    $('callTabs').style.setProperty('--selection',english?index:3-index);
  }
  function selectCallPage(id){
    if(id!=="peoplePane"&&!$("book").hidden)closeBook();
    positionSelection(callTabs.findIndex(tab=>tab.dataset.page===id));
    if(document.activeElement.matches('#callsPage input,#callsPage select'))document.activeElement.blur();
    document.querySelector("#callsPage .callCard").hidden=id!=="recentsPane";
    for(const tab of callTabs){
      const on=tab.dataset.page===id;
      tab.setAttribute('aria-pressed',String(on));
      $(tab.dataset.page).hidden=!on;
    }
    $('callsPage').scrollTop=0;
    if(id==='dialPane'){loadLines();suggest();if(contactsAllowed&&!contacts.length)loadContacts().then(suggest);}
    else linesRevision++;
    if(id==='peoplePane'){
      showPeople();
      if(contactsAllowed&&!contacts.length)loadContacts().then(showPeople);
    }
  }
  // Capture only horizontal motion inside the segmented control. Up/down
  // still scrolls and a right swipe elsewhere remains the back gesture.
  const strip=$('callTabs');
  let sliding=null,ignoreClick=0;
  function switchTab(tab){
    if(tab.getAttribute('aria-pressed')!=='true')selectCallPage(tab.dataset.page);
    else $('callsPage').scrollTop=0;
  }
  callTabs.forEach(tab=>tab.onclick=e=>{
    if(!e.detail || performance.now()>ignoreClick)switchTab(tab);
  });
  strip.onpointerdown=e=>{
    ignoreClick=0;
    if(e.isPrimary && e.button===0)sliding={x:e.clientX,y:e.clientY,id:e.pointerId};
  };
  strip.onpointermove=e=>{
    if(sliding?.id!==e.pointerId)return;
    if(!sliding.tab){
      if(Math.abs(e.clientY-sliding.y)>9){sliding=null;return;}
      if(Math.abs(e.clientX-sliding.x)<8)return;
      strip.setPointerCapture(e.pointerId);
      strip.classList.add('sliding');
    }
    const box=strip.getBoundingClientRect(), w=(box.width-10)/4;
    const x=Math.min(3,Math.max(0,(e.clientX-box.left-5)/w-.5));
    sliding.tab=callTabs[english?Math.round(x):3-Math.round(x)];
    strip.style.setProperty('--drag-tab',x);
  };
  strip.onpointerup=strip.onpointercancel=strip.onlostpointercapture=e=>{
    // Touch starts with implicit capture on the child button. Its loss
    // bubbles here when the strip takes over, while the drag is still live.
    if(sliding?.id!==e.pointerId || (e.type==='lostpointercapture' && e.target!==strip))return;
    strip.classList.remove('sliding');
    if(sliding.tab && e.type==='pointerup'){
      ignoreClick=performance.now()+350;
      switchTab(sliding.tab);
    }
    sliding=null;
  };
  function pickNumber(value){
    const n=ascii(value);
    number.value=n;
    $('dialResult').textContent='';
    selectCallPage('dialPane');
  }
  function showPeople(){
    if($('peoplePane').hidden||$('callsPage').hidden)return;
    const term=$('callSearch').value.trim().toLowerCase();
    const matches=contactsAllowed?contacts.filter(c=>c.name.toLowerCase().includes(term)||ascii(c.number).includes(ascii(term))):[];
    const list=$('callPeople');
    list.replaceChildren();
    if(!matches.length)list.textContent=contactsAllowed?tr('مخاطبی پیدا نشد'):tr('اشتراک مخاطبین را در اندروید روشن کن.');
    let start=0;
    function more(){
      for(const c of matches.slice(start,start+50)){
        const button=element('button','','glass personLine');
        const label=element('b',c.name||c.number), num=element('small',c.number);
        button.dir=document.documentElement.dir;
        num.dir='ltr';label.dir='auto';button.append(avatar(c.name||'?',c.number),label,num);
        button.onclick=()=>pickNumber(c.number);list.append(button);
      }
      start+=50;
      if(start<matches.length){
        const next=element('button',tr('بیشتر'));
        next.prepend(glyph('plus'));
        next.onclick=()=>{next.remove();more();};list.append(next);
      }
    }
    more();
  }
  let bookRevision=0,offset=0,person,editing=false;
  const editor=$('contactEditor'),bookState=$('bookState');
  function closeBook(){
    bookRevision++;offset=0;person=null;
    $('bookRows').replaceChildren();editor.reset();
    $('book').hidden=editor.hidden=true;
    $('bookOpen').hidden=$('callPeople').hidden=$('callSearch').hidden=false;
    bookState.textContent='';
  }
  window.closeContactBook=closeBook;
  $('bookClose').onclick=closeBook;
  $('cancelPerson').onclick=()=>{editor.hidden=true;person=null;editor.reset();};
  function choosePerson(c){
    if(editing)return;
    person=c;editor.hidden=false;editor.reset();
    $('editName').value=c.name||'';
    $('editNumber').value=c.numbers[0]||'';
    $('editNumber').disabled=c.numbers.length>1;
    editor.scrollIntoView({block:'center'});
  }
  async function directory(reset=false){
    if(reset){closeBook();$('bookOpen').hidden=$('callPeople').hidden=$('callSearch').hidden=true;$('book').hidden=false;}
    const rev=++bookRevision;
    const done=localWait(bookState);
    $('bookMore').disabled=true;
    bookState.textContent=tr('در حال دریافت…');
    try{
      const d=await tool('directory',{offset});
      if(rev!==bookRevision)return;
      if(d.status!=='ok')throw Error();
      for(const c of d.rows){
        const row=element(c.key?'button':'div','','glass personLine');
        const label=element('b',c.name||tr('ناشناس'));
        const icon=avatar(c.name||'?');
        if(c.photo){icon.dataset.photo=c.photo;portraits.observe(icon);}
        const nums=element('small',c.numbers.join(' · '));nums.dir='ltr';
        row.append(icon,label,nums);
        if(c.key)row.onclick=()=>choosePerson(c);
        $('bookRows').append(row);
      }
      offset+=d.rows.length;
      $('bookMore').hidden=!d.more;
      bookState.textContent=digits(offset)+' · '+tr(d.edit?'برای ویرایش روی نام بزن.':'ویرایش مخاطبین را در اندروید فعال کن.');
    }catch{if(rev===bookRevision)bookState.textContent=tr('دسترسی مخاطبین و نسخهٔ اندروید را بررسی کن.');}
    finally{done();if(rev===bookRevision)$('bookMore').disabled=false;}
  }
  $('bookOpen').onclick=()=>directory(true);
  $('bookMore').onclick=()=>directory();
  async function picture(file){
    const img=new Image(),url=URL.createObjectURL(file);
    try{
      img.src=url;await img.decode();
      const side=Math.min(img.naturalWidth,img.naturalHeight);
      const canvas=document.createElement('canvas');canvas.width=canvas.height=320;
      canvas.getContext('2d').drawImage(img,(img.naturalWidth-side)/2,(img.naturalHeight-side)/2,side,side,0,0,320,320);
      return canvas.toDataURL('image/jpeg',.72).split(',')[1];
    }finally{URL.revokeObjectURL(url);}
  }
  async function savePerson(remove){
    if(editing||!person)return;
    const c=person;
    if(!confirm(tr(remove?'این مخاطب از اندروید و حساب همگام‌شده حذف شود؟':'تغییرات روی اندروید ذخیره شود؟')+'\n'+(c.name||'')))return;
    editing=true;
    try{
      const fields={key:c.key};
      if(!remove){
        if($('editName').value!==c.name)fields.name=$('editName').value;
        const input=$('editNumber');
        if(!input.disabled&&input.value!==(c.numbers[0]||''))fields.number=ascii(input.value).replace(/[ ()-]/g,'');
        if($('editPhoto').files[0])fields.image=await picture($('editPhoto').files[0]);
        if(Object.keys(fields).length===1)return;
      }
      if(person!==c)return;
      const result=await tool(remove?'deleteContact':'editContact',fields);
      if(result.status!=='ok')throw Error();
      if(person===c){directory(true);contactsDue=0;loadContacts();}
    }catch{if(person===c)bookState.textContent=tr('تغییر تأیید نشد. فهرست را دوباره باز کن.');}
    finally{editing=false;}
  }
  editor.onsubmit=e=>{e.preventDefault();savePerson(false);};
  $('deletePerson').onclick=()=>savePerson(true);
  window.syncCallContacts=showPeople;
  $('callSearch').oninput=showPeople;
  for(const [i,key] of [...'1234567890'].entries()){
    const btn=element('button',key);
    btn.append(element('small',['','ABC','DEF','GHI','JKL','MNO','PQRS','TUV','WXYZ',''][i]));
    btn.onclick=()=>{tone(key);if(number.value.length<16)number.value+=key;suggest();$('dialResult').textContent='';};
    if(key==='0')$('dialGrid').append($('plusKey'),btn,$('eraseKey'));else $('dialGrid').append(btn);
  }
  function suggest(){
    const box=$('suggestions'),q=ascii(number.value).replace(/^\+/,'');
    box.replaceChildren();
    if(!contactsAllowed||q.length<2||$('dialPane').hidden)return;
    for(const c of contacts.filter(c=>ascii(c.number).includes(q)&&ascii(c.number)!==ascii(number.value)).slice(0,3)){
      const b=element('button',c.name+' · '+c.number);
      b.onclick=()=>pickNumber(c.number);
      box.append(b);
    }
  }
  for(const [btn,field] of [['eraseKey','dialNumber'],['erase','number']]){
    let hold;
    const el=$(btn);
    el.addEventListener('pointerdown',e=>{
      if(e.button===0)hold=setTimeout(()=>{$(field).value='';$(field).dispatchEvent(new Event('input'));el.click();},550);
    });
    for(const event of ['pointerup','pointerleave','pointercancel'])el.addEventListener(event,()=>clearTimeout(hold));
  }
  number.oninput=$('voiceLine').onchange=()=>{suggest();$('dialResult').textContent='';};
  $('plusKey').onclick=()=>{
    if(!number.value.startsWith('+')){tone('+');number.value='+'+number.value;number.oninput();}
  };
  $('eraseKey').onclick=()=>{number.value=number.value.slice(0,-1);suggest();$('dialResult').textContent='';};
  const tool=(op,extra={})=>api('/tools',{op,...extra});
  window.requestMediaTrash=fields=>tool('trash',fields);
  let shownToken;
  window.showCallActions=({status,token})=>{
    const ended=!$('ongoing').hidden&&status==='idle';
    $('ongoing').hidden=!['ringing','active'].includes(status);
    $('noActive').hidden=!$('ongoing').hidden;
    $('noActive').textContent=tr(status==='idle'?'تماس فعالی ندارید.':'وضعیت تماس در دسترس نیست.');
    $('voiceLevels').hidden=status!=='active';
    if(ended){$('dialFeedback').textContent='';window.fetchHistory();}
    $('callPhase').textContent=tr(status==='ringing'?'تماس ورودی':'تماس روی اندروید');
    const bar=$('callActions'),result=$('controlResult');
    if(token===shownToken)return;
    shownToken=token;
    bar.replaceChildren();bar.hidden=!token;result.textContent='';
    if(!token)return;
    const options=status==='ringing'?[['answer','پاسخ'],['reject','رد تماس']]:[['end','قطع تماس']];
    for(const [action,label] of options){
      const b=element('button',tr(label),'primary');
      b.onclick=async()=>{
        if(token!==shownToken||!confirm(tr(label)+' · '+tr('صدا روی اندروید می‌ماند.')))return;
        for(const item of bar.children)item.disabled=true;
        try{
          const response=await tool('callControl',{token,action});
          if(response.status!=='submitted')throw Error();
          if(shownToken===token)result.textContent=tr('درخواست به اندروید ارسال شد.');
        }catch{if(shownToken===token)result.textContent=tr('وضعیت تماس را روی اندروید بررسی کن.');}
      };
      bar.append(b);
    }
  };
  for(const [id,delta] of [['voiceUp',1],['voiceDown',-1]])$(id).onclick=async()=>{
    const epoch=generation;
    try{
      const data=await tool('voiceVolume',{delta});
      if(data.status!=='ok')throw Error();
      $('controlResult').textContent=digits(data.level)+' / '+digits(data.max);
    }catch{if(epoch===generation)$('controlResult').textContent=tr('دسترسی صدا و وضعیت تماس را بررسی کن.');}
  };
  $('dialSubmit').onclick=async()=>{
    const n=ascii(number.value), info=$('dialResult'), epoch=generation;
    const line=$('voiceLine').value, lineName=$('voiceLine').selectedOptions[0]?.textContent||'';
    const current=()=>epoch===generation && ascii(number.value)===n && $('voiceLine').value===line;
    function report(text,state='warning'){
      if(!current())return;
      info.dataset.state=state;
      info.replaceChildren(glyph(state==='done'?'tick':state==='busy'?'history':'infoIcon'),text);
      if(!$('dialPane').hidden)$('callsPage').scrollTop=0;
    }
    number.blur();
    if(!line&&$('voiceLine').options.length>2){report(tr('خط تماس را انتخاب کن.'));return;}
    if(!/^[+]?[0-9]{8,15}$/.test(n)){report(tr('شمارهٔ عادی ۸ تا ۱۵ رقمی وارد کن.'));return;}
    $('dialSubmit').disabled=true;
    report(tr('در حال بررسی خط…'),'busy');
    try{
      const data=await tool('prepare',{number:n,line});
      if(!current()||$('dialPane').hidden){info.textContent='';return;}
      if(data.status==='unavailable'){report(tr('خط انتخابی در دسترس نیست.'));await loadLines();return;}
      if(!data.ticket){report(tr('اجازهٔ تماس از آیفون را در اندروید فعال کن.'));return;}
      if(!confirm(tr('تماس هزینه‌دار از اندروید با این شماره؟')+'\n'+n+'\n'+lineName)){info.textContent='';return;}
      report(tr('در حال ارسال درخواست تماس…'),'busy');
      const d=await tool('dial',{ticket:data.ticket});
      if(d.status==='unavailable'){report(tr('خط انتخابی در دسترس نیست.'));return;}
      if(d.status==='submitted'){
        report(tr('درخواست به اندروید سپرده شد.'),'done');
        if(current()&&!$('dialPane').hidden){
          $('dialFeedback').textContent=info.textContent+' '+lineName+' · '+tr('ممکن است شماره‌گیر اندروید دوباره خط را بپرسد.');
          selectCallPage('activePane');
        }
      }
      else report(d.status==='wait'?tr('کمی صبر کن و دوباره تلاش کن.'):tr('اندروید درخواست را نپذیرفت.'));
    }catch{report(tr('نتیجه نامشخص است. وضعیت گوشی را بررسی کن.'));}
    finally{if(generation===epoch)$('dialSubmit').disabled=false;}
  };
  let frameTimer,stream=0,watching=false,filesKey='',noteChanged=false,toolId=0,pendingTool=0;
  function showImage(node,content,type){
    const bytes=Uint8Array.from(atob(content),ch=>ch.charCodeAt(0));
    const url=URL.createObjectURL(new Blob([bytes],{type}));
    // Release both listeners on either outcome, including superseded frames.
    const release=()=>{
      node.removeEventListener('load',release);
      node.removeEventListener('error',release);
      URL.revokeObjectURL(url);
    };
    node.addEventListener('load',release);
    node.addEventListener('error',release);
    node.src=url;
  }
  let screenTimer,screenRev=0,lastTicket='',gesture,interactive=false,resumeFrames=false;
  const image=$('castFrame'),touch=$('touchSwitch');
  image.addEventListener('load',()=>{if(image.naturalHeight)image.style.setProperty('--aspect',String(image.naturalWidth/image.naturalHeight));});
  function cancelScreenWait(){clearTimeout(screenTimer);screenRev++;waitingScreen=0;resumeFrames=false;}
  function setTouch(on){
    interactive=on;gesture=null;
    touch.setAttribute('aria-pressed',String(on));
    image.classList.toggle('interactive',on);
  }
  touch.onclick=()=>setTouch(!interactive);
  image.onpointerdown=e=>{
    if(!interactive||!e.isPrimary||!watching||!lastTicket)return;
    image.setPointerCapture(e.pointerId);
    gesture={id:e.pointerId,x:e.clientX,y:e.clientY,start:performance.now()};
  };
  image.onpointercancel=()=>gesture=null;
  image.onpointerup=async e=>{
    const g=gesture;gesture=null;
    if(!interactive||!watching||!lastTicket||g?.id!==e.pointerId)return;
    const r=image.getBoundingClientRect(),clamp=n=>Math.min(1,Math.max(0,n));
    const point=(x,y)=>[clamp((x-r.left)/r.width),clamp((y-r.top)/r.height)];
    const [x,y]=point(g.x,g.y),[toX,toY]=point(e.clientX,e.clientY);
    try{
      const d=await tool('touch',{x,y,toX,toY,ticket:lastTicket,duration:Math.round(performance.now()-g.start)});
      if(d.status!=='submitted')throw Error();
    }catch{if(watching)$('screenState').textContent=tr('لمس انجام نشد. اشتراک کل صفحه را بررسی کن.');}
  };
  function expand(on){
    panel.classList.toggle('cinema',on);
    $('expandScreen').textContent=tr(on?'خروج از تمام صفحه':'تمام صفحه');
  }
  $('expandScreen').onclick=()=>expand(!panel.classList.contains('cinema'));
  function stopPreview(){
    expand(false);$('expandScreen').hidden=true;
    setTouch(false);lastTicket='';touch.hidden=true;
    stream++;watching=false;clearTimeout(frameTimer);
    $('castFrame').hidden=true;$('castFrame').removeAttribute('src');
    $('viewScreen').replaceChildren(glyph('displayIcon'),tr('مشاهدهٔ زنده'));
  }
  document.addEventListener('visibilitychange',()=>{
    if(document.hidden){resumeFrames=watching;stopPreview();}
    else if(active==='device'&&(resumeFrames||waitingScreen>Date.now()))waitForScreen();
  });
  function startFrames(){
    if(watching||document.hidden||active!=='device')return;
    cancelScreenWait();watching=true;
    $('viewScreen').replaceChildren(glyph('pauseIcon'),tr('مکث'));
    frame(++stream);
  }
  async function waitForScreen(){
    const revision=++screenRev;
    clearTimeout(screenTimer);
    if(resumeFrames)waitingScreen=Date.now()+12000;
    resumeFrames=false;
    if(document.hidden||active!=='device')return;
    try{
      const d=await tool('list');
      if(revision!==screenRev)return;
      if(d.screen){displayTools(d);startFrames();return;}
    }catch{}
    if(revision!==screenRev)return;
    if(waitingScreen>Date.now())screenTimer=setTimeout(waitForScreen,850);
    else $('screenState').textContent=tr('اشتراک صفحه شروع نشد.');
  }
  async function frame(id){
    try{
      const data=await tool('frame',{interactive});
      if(id!==stream)return;
      if(data.jpeg){
        lastTicket=data.ticket||'';touch.hidden=!lastTicket;
        if(!lastTicket)setTouch(false);
        showImage($('castFrame'),data.jpeg,'image/jpeg');
        $('expandScreen').hidden=$('castFrame').hidden=false;
      }else if(data.status!=='waiting')throw Error();
      frameTimer=setTimeout(()=>frame(id),interactive?110:255);
    }catch{if(id===stream){stopPreview();$('screenState').textContent=tr('دریافت تصویر متوقف شد.');}}
  }
  $('viewScreen').onclick=()=>{
    if(watching)return stopPreview();
    startFrames();
  };
  $('sharedTab').onclick=$('clipTab').onclick=e=>{
    const clip=e.currentTarget===$('clipTab');
    $('sharedPane').hidden=clip;$('clipPane').hidden=!clip;
    $('sharedTab').setAttribute('aria-pressed',String(!clip));
    $('clipTab').setAttribute('aria-pressed',String(clip));
  };
  $('copyAndroid').onclick=async()=>{
    try{
      await navigator.clipboard.writeText($('clipValue').textContent);
      $('copyAndroid').textContent=tr('کپی شد');
      setTimeout(()=>$('copyAndroid').textContent=tr('کپی'),1500);
    }catch{$('noteState').textContent=tr('متن را دستی کپی کن.');}
  };
  $('removeContact').onclick=async()=>{
    const button=$('removeContact'),target=thread,epoch=generation;
    button.disabled=true;
    const matches=[];
    const current=()=>epoch===generation&&target===thread&&!$('actions').hidden;
    try{
      let offset=0;
      do{
        const data=await tool('directory',{offset});
        if(!current())return;
        if(!data.edit||!data.rows?.length)throw Error();
        matches.push(...data.rows.filter(c=>c.numbers.some(n=>same(n,target))));
        if(matches.length>1)throw Error();
        if(!data.more)break;
        offset+=data.rows.length;
      }while(offset<50000);
      if(offset>=50000||!matches[0]?.key)throw Error();
      const c=matches[0];
      if(!confirm(tr('حذف مخاطب از اندروید؟')+'\n'+c.name+'\n'+c.numbers.join(' · ')))return;
      if((await tool('deleteContact',{key:c.key})).status!=='ok')throw Error();
      contactsDue=0;loadContacts();
      if(current())hideSheet();
    }catch{if(current())$('actionInfo').textContent=tr('مخاطب یکتا و مجوز ویرایش لازم است.');}
    finally{button.disabled=false;}
  };
  let lensTimer,lensID=0,lensUntil=0,lensMisses=0;
  function endLens(){
    if(!$('stopLens').hidden)tool('camera',{command:'stop'}).catch(()=>{});
    clearTimeout(lensTimer);lensID++;
    $('lens').hidden=$('stopLens').hidden=true;
    $('startLens').hidden=false;$('lensImage').removeAttribute('src');$('lensState').textContent='';
  }
  async function readLens(command=''){
    clearTimeout(lensTimer);
    const id=++lensID;
    if(command)$('snap').disabled=$('flipLens').disabled=true;
    try{
      const d=await tool('camera',{command});
      if(id!==lensID)return;
      if(!['starting','pending','live','saved','failed','off'].includes(d.status))throw Object.assign(Error(),{status:403});
      if(d.status==='off'&&Date.now()>lensUntil)throw Error();
      lensMisses=0;
      if(d.jpeg){
        lensUntil=0;
        $('lens').hidden=false;
        $('lensImage').style.transform='rotate('+(Number(d.rotation)||0)+'deg)';
        showImage($('lensImage'),d.jpeg,'image/jpeg');
        $('lensState').textContent=tr(({saved:'عکس ذخیره شد.',failed:'ثبت عکس انجام نشد.',pending:'در حال ثبت…'})[d.status]||'دوربین زنده');
      }
      $('snap').disabled=$('flipLens').disabled=!d.jpeg||d.status==='pending';
      lensTimer=setTimeout(()=>readLens(),d.jpeg?250:850);
    }catch(error){
      if(id!==lensID)return;
      if(error.status!==403 && error.status!==401 && ++lensMisses<=4){
        $('lensState').textContent=tr('تلاش دوباره');
        $('snap').disabled=$('flipLens').disabled=true;
        // Read state only. A lost response must never duplicate a capture.
        lensTimer=setTimeout(()=>readLens(),1000);
        return;
      }
      endLens();
      $('lensState').textContent=tr('دریافت تصویر متوقف شد.');
    }
  }
  $('startLens').onclick=async()=>{
    const id=++lensID;
    $('startLens').hidden=false;$('startLens').disabled=true;
    try{
      const d=await tool('cameraStart');
      if(id!==lensID)return;
      if(d.status!=='prompt')throw Error();
      $('startLens').hidden=true;$('stopLens').hidden=false;
      $('lensState').textContent=tr('اعلان دوربین را در اندروید لمس کن.');
      lensMisses=0;lensUntil=Date.now()+60000;readLens();
    }catch{if(id===lensID)$('lensState').textContent=tr('مجوز دوربین و اعلان اندروید را بررسی کن.');}
    finally{$('startLens').disabled=false;}
  };
  $('snap').onclick=()=>readLens('take');
  $('flipLens').onclick=()=>readLens('flip');
  $('stopLens').onclick=endLens;
  document.addEventListener('visibilitychange',()=>{if(document.hidden)endLens();});
  const audioTypes={
    flac:'audio/flac',fla:'audio/flac',alac:'audio/mp4',m4a:'audio/mp4',m4b:'audio/mp4',mp3:'audio/mpeg',
    mp2:'audio/mpeg',wav:'audio/wav',ogg:'audio/ogg',oga:'audio/ogg',opus:'audio/ogg',
    aac:'audio/aac',aif:'audio/aiff',aiff:'audio/aiff',amr:'audio/amr',wma:'audio/x-ms-wma',
    caf:'audio/x-caf',mka:'audio/x-matroska',weba:'audio/webm',mid:'audio/midi',midi:'audio/midi'
  };
  function audioMime(f){
    const mime=String(f.mime||f.mimeType||f.type||'').split(';')[0].trim().toLowerCase();
    if(mime.startsWith('audio/'))return mime;
    const ext=/\.([a-z0-9]+)$/i.exec(f.name?.replace(/[\u200b-\u200f\u202a-\u202e\u2066-\u2069]/g,'').normalize('NFKC').trim())?.[1].toLowerCase();
    return Object.prototype.hasOwnProperty.call(audioTypes,ext)?audioTypes[ext]:'';
  }
  function fileRow(f){
    const title=f.name||tr('ناشناس');
    const ext=title.split('.').pop().toLowerCase();
    const type=f.folder?'folder':audioMime(f)?'music':/^(jpe?g|png|heic|webp|gif|avif|svg)$/.test(ext)?'picture':
      /^(mp4|mov|m4v|webm|mkv)$/.test(ext)?'filmIcon':ext==='pdf'?'pdf':
      /^(zip|rar|7z|gz)$/.test(ext)?'archive':'file';
    const row=element(f.folder?'button':'div','','fileRow');
    row.dir=document.documentElement.dir;
    const art=element('span','','fileIcon '+type), meta=element('span','','fileMeta');
    art.append(glyph(type==='pdf'?'file':type));
    const name=element('b',title);
    name.dir='auto';
    const size=f.size==null||f.size<0?tr('حجم نامشخص'):f.size>=1048576?digits(f.size/1048576)+' MB':digits(Math.ceil(f.size/1024))+' KB';
    meta.append(name,element('small',f.folder?tr('پوشه'):size));
    row.append(art,meta);
    if(f.folder){
      row.append(glyph('chevron'));
      row.dataset.folder=f.id;
      row.onclick=()=>browse(f.id,0,title);
    }else{
      const get=element('button','','fileDownload');
      get.disabled=f.available===false;
      get.setAttribute('aria-label',(get.disabled?tr('دریافت ممکن نیست'):tr('دانلود'))+' '+title);
      get.append(glyph('downloadIcon'));
      const state=element('small','','downloadState');
      state.setAttribute('role','status');
      if(get.disabled)state.textContent=tr('دریافت ممکن نیست');
      meta.append(state);
      get.onclick=()=>downloadFile(f,get,state);
      row.onclick=e=>{
        if(!e.target.closest('button,audio,a')&&!row.querySelector('.removeFile:not([hidden])'))get.click();
      };
      row.append(get);
      if(type==='music'&&!get.disabled){
        const play=element('button',tr('پخش موسیقی'),'playTrack');
        play.prepend(glyph('music'));
        play.setAttribute('aria-label',tr('پخش موسیقی')+' '+title);
        const audio=document.createElement('audio');audio.controls=true;audio.hidden=true;
        audio.onerror=()=>{
          state.textContent=tr('پخش این فایل در مرورگر ممکن نیست. می‌توانی آن را دانلود کنی.');
          play.hidden=audio.hidden=true;
        };
        play.onclick=()=>downloadFile(f,play,state,audio);
        meta.append(play);row.append(audio);
      }
      if(f.trash){
        const remove=element('button',tr('انتقال به سطل زباله'),'removeFile');
        remove.hidden=true;meta.append(remove);
        let timer;
        row.onpointerdown=e=>{if(!e.target.closest('button,audio'))timer=setTimeout(()=>remove.hidden=false,600);};
        row.onpointerup=row.onpointercancel=row.onpointerleave=()=>clearTimeout(timer);
        row.oncontextmenu=e=>{e.preventDefault();remove.hidden=false;};
        remove.onclick=async()=>{
          if(!confirm(tr('این مورد به سطل زبالهٔ اندروید منتقل شود؟')+'\n'+title))return;
          remove.disabled=true;
          try{
            const d=await tool('fileTrash',{tree:folderKey,id:f.id});
            if(d.status!=='removed')throw Error();
            row.remove();
          }catch{state.textContent=tr('حذف تأیید نشد.');remove.disabled=false;}
        };
      }
    }
    return row;
  }
  async function downloadFile(f,button,state,player){
    const peer=session,epoch=generation;
    if(!peer?.key||!confirm(tr('دریافت فایل؟')+'\n'+f.name))return;
    button.disabled=true;
    button.classList.add('busy');
    button.classList.remove('received');
    button.replaceChildren(glyph('refresh'));
    state.textContent=tr('در حال دریافت…');
    const abort=new AbortController(),timeout=setTimeout(()=>abort.abort(),120000);
    try{
      const url=new URL('/shared-file',peer.url);url.searchParams.set('id',f.id);
      const r=await fetch(url,{headers:{Authorization:'Bearer '+peer.key},signal:abort.signal,cache:'no-store',credentials:'omit',redirect:'error',referrerPolicy:'no-referrer'});
      if(!r.ok)throw Error();
      const blob=await r.blob();
      if(epoch!==generation||session!==peer||!button.isConnected||blob.size!==f.size)throw Error();
      if(player){
        const media=blob.type.startsWith('audio/')?blob:blob.slice(0,blob.size,audioMime(f));
        const url=URL.createObjectURL(media);
        player.src=url;player.hidden=false;
        player.dataset.url=url;
        button.hidden=true;
        state.textContent='';
        player.play().catch(error=>{
          if(error.name==='NotAllowedError')state.textContent=tr('برای پخش دوباره بزن.');
        });
        return;
      }
      const a=document.createElement('a');
      a.href=URL.createObjectURL(blob);a.download=f.name.replace(/[\\/\u0000-\u001f]/g,'_');
      document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(a.href),60000);
      button.classList.add('received');
      button.replaceChildren(glyph('tick'));
      state.textContent=tr('دریافت شد');
      if(navigator.canShare&&navigator.share){
        const ext=a.download.split('.').pop().toLowerCase();
        const type=({jpg:'image/jpeg',jpeg:'image/jpeg',png:'image/png',pdf:'application/pdf',txt:'text/plain',mp4:'video/mp4'})[ext]||blob.type;
        const files=[new File([blob],a.download,{type})];
        if(navigator.canShare({files})){
          button.replaceChildren(glyph('share'));
          button.setAttribute('aria-label',tr('اشتراک فایل')+' '+a.download);
          button.onclick=async()=>{
            if(session!==peer||epoch!==generation)return;
            try{await navigator.share({files});}
            catch(e){if(e.name!=='AbortError')state.textContent=tr('اشتراک فایل ممکن نشد.');}
          };
        }
      }
    }catch{
      if(epoch===generation){
        state.textContent=tr('دریافت ناموفق بود. دوباره تلاش کن.');
        button.replaceChildren(glyph(player?'music':'downloadIcon'));
      }
    }finally{clearTimeout(timeout);button.disabled=false;button.classList.remove('busy');}
  }
  let folderKey='',folderNames=[],folderOffset=0,folderRequest=0;
  let nextOffset=null,folderScroll=[],browsing=false,appending=false,queuedFolder=null;
  function moreFiles(){
    if(active==='files'&&nextOffset!==null&&panel.scrollHeight-panel.scrollTop-panel.clientHeight<260)
      browse('',nextOffset,'',true);
  }
  panel.addEventListener('scroll',moreFiles,{passive:true});
  let saveTimer,saving=false,waitingScreen=0;
  async function browse(dir='',offset=0,label='',append=false){
    // Android owns the directory stack. Send one mutation at a time.
    if(!folderKey||active!=='files')return;
    if(browsing){
      if(appending&&dir)queuedFolder={dir,label};
      return;
    }
    browsing=true;appending=append;queuedFolder=null;
    const revision=++folderRequest,epoch=generation;
    nextOffset=null;
    const currentTop=panel.scrollTop;
    const parent=dir==='up' && folderScroll[folderScroll.length-1];
    const rows=$('folderRows');
    const done=localWait($('panelTitle'));
    rows.setAttribute('aria-busy','true');
    try{
      let d=await tool('browse',{tree:folderKey,dir,offset});
      if(revision!==folderRequest)return;
      if(d.status!=='ok')throw Error();
      // Retrieve previously visited pages before swapping the list so the
      // parent's saved scroll offset is valid on the very first paint.
      const records=d.rows.slice();
      while(parent && d.append && d.more && d.rows.length && records.length<parent.count){
        const next=d.offset+d.rows.length;
        d=await tool('browse',{tree:folderKey,dir:'',offset:next});
        if(revision!==folderRequest)return;
        if(d.status!=='ok'||d.offset!==next)throw Error();
        records.push(...d.rows);
      }
      folderOffset=d.offset;
      if(dir==='root'){folderNames=[];folderScroll=[];}
      else if(dir==='up'){folderScroll.pop();folderNames.pop();}
      else if(dir){
        const index=Array.from(rows.children).findIndex(row=>row.dataset.folder===dir);
        folderScroll.push({top:currentTop,count:Math.max(index+1,rows.childElementCount)});
        folderNames.push(label);
      }
      $('folderPath').textContent=folderNames.join(' / ')||tr('پوشهٔ مشترک');
      $('folderUp').hidden=!d.depth;
      $('prevFolder').hidden=!!d.append||!d.offset;$('nextFolder').hidden=!d.more;
      const nodes=records.map(fileRow);
      if(append)rows.append(...nodes);
      else rows.replaceChildren(...nodes);
      if(d.append&&d.more&&d.rows.length){
        nextOffset=d.offset+d.rows.length;
        requestAnimationFrame(moreFiles);
      }
      status.textContent=rows.childElementCount?'':tr('پوشه خالی است.');
      if(!append){
        panel.scrollTop=parent?.top||0;
        const restored=panel.scrollTop;
        if(parent&&restored!==parent.top)requestAnimationFrame(()=>{
          if(revision===folderRequest&&panel.scrollTop===restored)panel.scrollTop=parent.top;
        });
      }
    }catch{
      if(epoch===generation&&revision===folderRequest){
        if(append)nextOffset=offset;
        else if(dir)folderKey='';
        status.textContent=tr('دریافت پوشه انجام نشد.');
      }
    }finally{
      done();
      if(revision===folderRequest){
        browsing=false;appending=false;rows.removeAttribute('aria-busy');
        const pending=queuedFolder;queuedFolder=null;
        if(pending)browse(pending.dir,0,pending.label);
      }
    }
  }
  $('folderUp').onclick=goBack;
  $('prevFolder').onclick=()=>browse('',Math.max(0,folderOffset-80));
  $('nextFolder').onclick=()=>nextOffset===null?browse('',folderOffset+80):browse('',nextOffset,'',true);
  $('filesApp').onclick=()=>open('files');
  $('notesApp').onclick=()=>open('notes');
  async function saveText(){
    clearTimeout(saveTimer);
    if(!noteChanged||saving||active!=='notes'||$('noteArea').hidden)return;
    const epoch=generation,text=$('noteText').value;
    saving=true;
    $('noteState').textContent=tr('در حال ارسال…');
    try{
      const data=await tool('write',{text});
      if(data.status!=='ok')throw Error();
      if(text===$('noteText').value){
        noteChanged=false;
        $('noteState').textContent=tr('روی اندروید ذخیره شد');
        $('noteSend').hidden=true;
      }
    }catch{
      if(epoch===generation){
        $('noteState').textContent=tr('متن ارسال نشد.');
        $('noteSend').hidden=false;
      }
    }finally{
      if(epoch===generation){
        saving=false;
        if(noteChanged&&text!==$('noteText').value)saveTimer=setTimeout(saveText,300);
      }
    }
  }
  async function loadLines(){
    const el=$('voiceLine'), revision=++linesRevision;
    $('dialSubmit').disabled=true;
    try{
      const d=await tool('lines');
      if(revision!==linesRevision || $('callsPage').hidden || $('dialPane').hidden)return;
      const old=el.value;
      el.replaceChildren(new Option(tr('خط پیش‌فرض اندروید'),''));
      for(const line of d.lines||[])el.add(new Option(line.label,line.id));
      if([...el.options].some(o=>o.value===old))el.value=old;
      if(el.options.length===2)el.selectedIndex=1;
      if(el.options.length>2){el.options[0].text=tr('خط تماس را انتخاب کن.');el.options[0].disabled=true;}
      $('linePicker').hidden=el.hidden=el.options.length<2;
    }catch{
      if(revision!==linesRevision)return;
      $('linePicker').hidden=el.hidden=true;el.replaceChildren();
    }finally{if(revision===linesRevision)$('dialSubmit').disabled=false;}
  }
  $('requestScreen').onclick=async()=>{
    cancelScreenWait();waitingScreen=Date.now()+90000;
    await tools('screen',{},'screenState');
    if(waitingScreen>Date.now())waitForScreen();
  };
  function displayTools(d){
    $('remoteGrid').hidden=false;
    $('torchOn').disabled=$('torchOff').disabled=!d.flash;
    $('wifiPanel').disabled=$('btPanel').disabled=!d.controls;
    if(!d.flash&&!d.controls)$('toolsInfo').textContent=tr('ابزارها را در تنظیمات اندروید فعال کن.');
    else if($('toolsInfo').textContent===tr('ابزارها را در تنظیمات اندروید فعال کن.'))$('toolsInfo').textContent='';
    if(!d.screen)stopPreview();
    $('screenState').textContent=tr(d.screen?'اشتراک صفحه روشن است.':'اشتراک صفحه را در تنظیمات اندروید شروع کن.');
    $('requestScreen').hidden=!!d.screen;
    $('viewScreen').hidden=$('stopScreen').hidden=!d.screen;
    if(waitingScreen>Date.now()){
      if(d.screen&&active==='device')startFrames();
      else $('screenState').textContent=tr('اعلان اندروید را لمس و نمایش صفحه را تأیید کن.');
    }
    if(active==='files'){
      $('directory').hidden=!d.tree;
      if(folderKey!==(d.tree||'')){
        folderNames=[];folderScroll=[];nextOffset=null;browsing=false;appending=false;queuedFolder=null;
        folderKey=d.tree||'';folderRequest++;
        $('folderRows').replaceChildren();
        if(folderKey)browse('root');
      }
      $('individual').hidden=$('sharedFiles').hidden=!d.files?.length;
    }
    const key=JSON.stringify(d.files||[]);
    if(key!==filesKey){
      filesKey=key;
      $('noteAttachments').hidden=!d.files?.length;
      $(active==='notes'?'clipFiles':'sharedFiles').replaceChildren(...(d.files||[]).map(fileRow));
    }
    $('noteArea').hidden=!d.notes;
    $('clipValue').textContent=d.notes&&d.androidClip||tr('هنوز متنی از اندروید دریافت نشده است.');
    $('copyAndroid').disabled=!d.androidClip;
    if(!d.notes){clearTimeout(saveTimer);noteChanged=false;$('noteText').value='';$('noteState').textContent=tr('متن مشترک را در تنظیمات اندروید فعال کن.');}
    else if(!noteChanged&&document.activeElement!==$('noteText')){
      $('noteText').value=d.text||'';
      if($('noteState').textContent===tr('متن مشترک را در تنظیمات اندروید فعال کن.'))$('noteState').textContent='';
    }
  }
  async function tools(op,extra={},target='toolsInfo'){
    if(pendingTool&&op==='list'&&target==='toolsInfo')return;
    const epoch=generation;
    const sequence=++toolId;pendingTool=sequence;
    try{
      const d=await tool(op,extra);
      if(sequence!==toolId)return;
      if(d.status==='prompt'){$(target).textContent=tr(op==='screen'?'اعلان اندروید را لمس و نمایش صفحه را تأیید کن.':'اعلان تنظیمات را روی اندروید لمس کن.');return;}
      if(op==='screen'&&!d.screen)waitingScreen=0;
      if(d.status==='wait'){$(target).textContent=tr('کمی صبر کن و دوباره تلاش کن.');return;}
      if(d.status==='blocked'){$(target).textContent=tr('اعلان‌های JX Connect را در اندروید فعال کن.');return;}
      if(d.status!=='ok')throw Error();
      if(op==='write')noteChanged=false;
      if(active==='notes'||active==='files')status.textContent='';
      displayTools(d);
      if(op!=='list')$(target).textContent=tr('درخواست ثبت شد');
    }catch{
      if(epoch!==generation)return;
      if(op==='list'&&$('stopLens').hidden&&!watching)$('remoteGrid').hidden=true;
      if(op==='screen')waitingScreen=0;
      const where=op==='list'&&active!=='device'?status:$(target);
      where.textContent=tr('اتصال و دسترسی‌های JX Connect ۰٫۱۶ را بررسی کن.');
    }finally{if(sequence===pendingTool)pendingTool=0;}
  }
  $('torchOn').onclick=()=>tools('torch',{on:true});
  $('torchOff').onclick=()=>tools('torch',{on:false});
  $('wifiPanel').onclick=()=>tools('wifi');
  $('btPanel').onclick=()=>tools('bluetooth');
  $('stopScreen').onclick=()=>{stopPreview();tools('stopScreen',{},'screenState');};
  $('noteText').oninput=e=>{
    noteChanged=true;$('noteState').textContent='';
    clearTimeout(saveTimer);
    if(!e.isComposing)saveTimer=setTimeout(saveText,550);
  };
  $('noteText').oncompositionend=()=>{clearTimeout(saveTimer);saveTimer=setTimeout(saveText,550);};
  $('noteSend').onclick=saveText;
  $('noteRead').onclick=async()=>{
    if(saving)return;
    if(noteChanged&&!confirm(tr('متن فعلی جایگزین شود؟')))return;
    noteChanged=false;await tools('list',{},'noteState');
  };
  let copiedTimer;
  function clearCopied(){
    clearTimeout(copiedTimer);
    $('noteCopy').classList.remove('copied');
    $('noteCopy').querySelector('use').setAttribute('href','#copy');
  }
  $('noteCopy').onclick=async()=>{
    const epoch=generation, value=$('noteText').value;
    clearCopied();
    try{
      await navigator.clipboard.writeText(value);
      if(epoch!==generation||value!==$('noteText').value)return;
      $('noteCopy').classList.add('copied');
      $('noteCopy').querySelector('use').setAttribute('href','#tick');
      copiedTimer=setTimeout(clearCopied,1600);
      $('noteState').textContent='';
    }catch{
      if(epoch!==generation)return;
      $('noteText').select();
      $('noteState').textContent=tr('متن را دستی کپی کن.');
    }
  };
  let pendingHistory;
  window.fetchHistory=async()=>{
    if(pendingHistory===generation)return;
    pendingHistory=generation;
    if(!lastHistory)$('historyState').textContent=tr('در حال دریافت…');
    const epoch=generation, revision=++historyRevision;
    const done=lastHistory ? null : localWait($('historyState'));
    try{
      const d=await api('/history');
      if($('callsPage').hidden || revision!==historyRevision)return;
      $('historyState').textContent=d.status==='off'?tr('اجازهٔ تماس‌های اخیر را در اندروید فعال کن.'):d.rows?.length?'':tr('تماسی ثبت نشده است.');
      const signature=JSON.stringify([d.rows,(d.rows||[]).map(r=>r.number&&[labelFor(r.number),photos.get(phoneKey(r.number))])]);
      if(signature===lastHistory)return;
      lastHistory=signature;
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
        if(r.number&&photos.has(phoneKey(r.number)))arrow.replaceChildren(avatar(r.name||r.number,r.number));
        item.append(arrow,element('b',(r.number&&labelFor(r.number))||r.name||r.number||tr('ناشناس')),element('small',time(r.date)),
          element('span',[kinds[r.type]||tr('تماس'),duration].filter(Boolean).join(' · ')));
        if(r.type===3)item.classList.add('missed');
        if(r.number && /^[+]?[0-9]{8,15}$/.test(ascii(r.number))){
          item.tabIndex=0;item.setAttribute('role','button');
          item.onclick=()=>pickNumber(r.number);
          item.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();item.click();}};
        }
        return item;
      }));
    }catch{if(generation===epoch && revision===historyRevision)$('historyState').textContent=required();}
    finally{done?.();if(pendingHistory===epoch)pendingHistory=null;}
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
      if(row.icon){
        const icon=document.createElement('img');icon.className='avatar';icon.alt='';
        showImage(icon,row.icon,'image/png');head.prepend(icon);
      }else head.prepend(avatar(row.app||'?'));
      card.append(head);
      if(row.title)card.append(element('b',row.title));
      if(row.body)card.append(element('p',row.body));
      for(const [key,label] of [['reply',tr('پاسخ')],['read',tr('خوانده شد')],['clear',tr('پاک کردن')]]){
        if(!row[key])continue;
        const b=element('button',label);
        b.prepend(glyph({reply:'replyIcon',read:'tick',clear:'trashIcon'}[key]));
        b.onclick=()=>act(row,key,b);card.append(b);
      }
      return card;
    }));
  }
  window.syncPhone=async()=>{
    if(loading || document.hidden || (active==='device'&&!$('stopLens').hidden))return;
    if(!$('callsPage').hidden)return window.fetchHistory();
    if(!active){ if (!$('hub').hidden && inbox.classList.contains('home')) await syncModel(); return; }
    const epoch=generation;
    loading=true;
    try{
      if(active==='notes'||active==='files'){if(!browsing)await tools('list');}
      else if(active==='notices'){
        let result;
        try{result=await api('/notices');}
        catch(error){
          if(error.status===403||error.status===401||epoch!==generation)throw error;
          await new Promise(resolve=>setTimeout(resolve,650));
          if(epoch!==generation||document.hidden)return;
          result=await api('/notices');
        }
        notices(result);
      }
      else {
        showDevice(await api('/device'));
        tools('list');
        if(!changing){
          const revision=audioRevision, d=await api('/audio');
          if(!changing && revision===audioRevision)showAudio(d,false);
        }
      }
    }catch(error){
      if(epoch===generation)status.textContent=error.status===403?required():tr('تلاش دوباره');
    }
    finally{if(epoch===generation)loading=false;}
  };
  let start;
  panel.addEventListener('touchstart',e=>{start=e.touches.length!==1 || e.target.closest('input,button:not(.fileRow),textarea,select,#levels,#castFrame,audio')?null:e.touches[0];},{passive:true});
  panel.addEventListener('touchcancel',()=>{start=null;});
  panel.addEventListener('touchend',e=>{
    const t=e.changedTouches[0];
    if(start&&t&&t.clientX-start.clientX>90&&Math.abs(start.clientY-t.clientY)<40)goBack();
    start=null;
  },{passive:true});
})();
