'use strict';
// The Android host exchanges short-lived descriptions only. No TURN, STUN or cloud relay.
(()=>{
  // The normal phone session never starts desktop discovery or WebRTC.
  if(!desktop && new URLSearchParams(location.search).get('laptop')!=='1')return;
  const native=!!(window.__jxDesktop&&window.ipc);
  const sendNative=op=>{if(native)window.ipc.postMessage(op);};
  const label=(fa,en)=>english?en:fa;
  const say=(fa,en)=>$('winInfo').textContent=label(fa,en);
  const hint=(fa,en)=>$('winHint').textContent=label(fa,en);
  const win=$('winPanel'), tabs=$('devices'), feed=$('desktopFeed');
  const hub=$('hub'), apps=hub.querySelector('.apps');
  const selected=()=>!win.hidden;
  const addresses=new Set();
  let link, offer, owner, hits=0, polling=false, deadline=0, mediaTimer, approval=0;
  const stop=$('emergencyStop');
  stop.onclick=()=>close();
  const open=()=>link?.channel?.readyState==='open';
  function packet(kind,value){
    if(!open()||link.channel.bufferedAmount>65536)return false;
    try{link.channel.send(JSON.stringify({kind,value}));return true;}catch{return false;}
  }
  function tab(laptop){
    win.hidden=!laptop;apps.hidden=laptop;
    $('mobileTab').setAttribute('aria-pressed',String(!laptop));
    $('laptopTab').setAttribute('aria-pressed',String(laptop));
    hub.scrollTop=0;
  }
  $('mobileTab').onclick=()=>tab(false);
  $('laptopTab').onclick=()=>tab(true);
  window.backFromLaptop=()=>{
    if(!selected()||hub.hidden||inbox.hidden)return false;
    tab(false);return true;
  };
  function render(){
    tabs.hidden=!desktop&&!link&&!offer&&!hits;
    $('winStatus').textContent=open()?label('متصل','Online'):offer?label('آماده','Ready'):label('قطع','Offline');
    $('winTitle').textContent=desktop?label('اشتراک این رایانه','Share this PC'):label('لپ‌تاپ','Laptop');
    $('connectWin').hidden=!!link;
    $('connectWin').disabled=!desktop&&!offer;
    $('connectWin').textContent=desktop?label('دعوت آیفون','Invite iPhone'):label('اتصال به لپ‌تاپ','Connect to laptop');
    $('endWin').hidden=!link;
    $('linkedWin').hidden=!open();
    stop.hidden=!desktop||!open();
    $('shareBar').hidden=!desktop;
    $('winNotices').hidden=$('allowMedia').hidden=!native;
    $('castWin').hidden=!navigator.mediaDevices?.getDisplayMedia;
    if(!link){
      if(desktop)say('هر دو دستگاه باید به همان اندروید وصل باشند. سپس در آیفون تب لپ‌تاپ را باز کن.','Connect both clients to the same Android, then open Laptop on iPhone.');
      else if(offer)say('رایانه آماده است. اتصال فقط روی شبکهٔ محلی انجام می‌شود.','Ready to connect on the local network.');
      else say('در ویندوز تب لپ‌تاپ را باز کن و دعوت آیفون را بزن.','On Windows open Laptop and choose Invite iPhone.');
    }
  }
  async function signal(data,peer=session){
    if(!peer?.key)throw Error();
    const ctrl=new AbortController(),timeout=setTimeout(()=>ctrl.abort(),5500);
    try{
      const response=await fetch(new URL('/screen-link',peer.url),{method:'POST',headers:{Authorization:'Bearer '+peer.key},body:JSON.stringify(data),
        credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer',signal:ctrl.signal});
      if(!response.ok)throw Error();
      return await response.json();
    }finally{clearTimeout(timeout);}
  }
  function disarm(){
    clearTimeout(mediaTimer);deadline=0;
    $('mediaKeys').hidden=true;
    $('allowMedia').textContent=label('اجازهٔ کنترل صدا','Allow media control');
    if(desktop){sendNative('stop-media');packet('media',false);}
  }
  function endCapture(){
    const stream=link?.stream;
    if(stream){
      link.stream=null;stream.getTracks().forEach(t=>t.stop());
      link.sender.replaceTrack(null).catch(()=>{});
      packet('view',false);
    }
    $('castWin').textContent=label('اشتراک پنجره یا نمایشگر','Share a window or screen');
    feed.hidden=true;feed.srcObject=null;
  }
  function close(notify=true){
    const old=link;
    if(old){
      endCapture();disarm();link=null;old.pc.close();
      if(notify)signal({action:'end',id:old.id},owner).catch(()=>{});
    }
    $('peerText').value='';$('peerLog').replaceChildren();$('pcAlerts').replaceChildren();
    $('winHint').textContent='';offer=null;render();
  }
  window.closeBridge=()=>{approval++;hits=0;close();tab(false);owner=null;};
  addEventListener('pagehide',()=>window.closeBridge());
  const keys=['up','down','mute','pause'];
  for(const btn of $('mediaKeys').children)btn.onclick=()=>packet('command',btn.dataset.media);
  $('allowMedia').onclick=()=>deadline>Date.now()?disarm():sendNative('allow-media');
  $('winNotices').onclick=()=>{
    hint('منتظر اجازهٔ ویندوز…','Waiting for Windows permission…');
    sendNative('notices');
  };
  function display(rows){
    const nodes=[];
    for(const row of rows.slice(0,30)){
      if(!Array.isArray(row)||row.length!==2||row.some(s=>typeof s!=='string'))continue;
      const item=document.createElement('article');
      item.dir='auto';item.append(element('b',row[0]),element('p',row[1]));
      nodes.push(item);
    }
    $('pcAlerts').replaceChildren(...nodes);
    if(!nodes.length)hint('اعلانی در دسترس نیست.','No notifications available.');
  }
  function log(body,local){
    const row=element('p',body);row.dir='auto';row.className=local?'mine':'theirs';
    const list=$('peerLog');list.append(row);
    if(list.childElementCount>40)list.firstChild.remove();
    list.scrollTop=list.scrollHeight;
  }
  $('peerForm').onsubmit=e=>{
    e.preventDefault();
    const text=$('peerText').value.trim();
    if(text&&packet('text',text)){log(text,true);$('peerText').value='';}
  };
  function channel(current,ch){
    current.channel=ch;
    ch.onopen=()=>{
      if(current!==link)return ch.close();
      render();say('اتصال مستقیم برقرار است.','Direct connection established.');
    };
    ch.onclose=()=>{if(current===link)close();};
    ch.onmessage=e=>{
      if(current!==link||typeof e.data!=='string'||e.data.length>32000)return;
      try{
        const {kind,value}=JSON.parse(e.data);
        if(kind==='text'&&typeof value==='string'&&value.length<=1000)log(value,false);
        if(desktop){
          if(kind==='command'&&keys.includes(value)&&Date.now()<deadline)sendNative(value);
          return;
        }
        if(kind==='view'){
          current.show=!!value;feed.hidden=!value;
          if(value)feed.play().catch(()=>{feed.controls=true;});
        }
        if(kind==='media')$('mediaKeys').hidden=value!==true;
        if(kind==='notices'&&Array.isArray(value))display(value);
      }catch{}
    };
  }
  const validIp=ip=>typeof ip==='string'&&parseLink('https://'+ip+':43871/#'+'a'.repeat(43));
  function addAddress(ip){
    if(!validIp(ip)||addresses.has(ip))return;
    addresses.add(ip);
    const btn=element('button',ip);btn.dir='ltr';
    btn.onclick=()=>{$('pcIp').value=ip;$('pcRequest').click();};
    $('lanList').append(btn);
  }
  window.jxNative=(key,val)=>{
    if(!native)return;
    if(key==='address')return addAddress(val);
    if(!open())return;
    if(key==='media'&&val===true){
      deadline=Date.now()+120000;
      clearTimeout(mediaTimer);mediaTimer=setTimeout(disarm,120000);
      $('allowMedia').textContent=label('قطع کنترل صدا','Disable controls');
      packet('media',true);
    }
    if(key==='notices'){
      if(Array.isArray(val)&&packet('notices',val))hint('فهرست از مسیر محلی ارسال شد.','Sent over the local connection.');
      else hint('ویندوز دسترسی اعلان نداد. ممکن است نسخهٔ بسته‌بندی‌شده لازم باشد.','Notifications unavailable. Windows may require package identity.');
    }
  };
  $('scanLan').hidden=!native;
  $('scanLan').onclick=()=>{
    addresses.clear();$('lanList').replaceChildren();sendNative('discover');
    $('scanLan').disabled=true;
    setTimeout(()=>{
      $('scanLan').disabled=false;
      if(!addresses.size&&$('pcFinish').hidden)$('pcState').textContent=label('گوشی پیدا نشد. کابل یا آدرس دستی را امتحان کن.','No device found. Try USB or a manual address.');
    },6200);
  };
  window.waitPcApproval=async url=>{
    const rev=++approval;
    for(let i=0;i<55&&rev===approval&&!session&&!$('pair').hidden;i++){
      await new Promise(r=>setTimeout(r,1800));
      if(rev!==approval||session||$('pair').hidden)return;
      const ctrl=new AbortController(),timer=setTimeout(()=>ctrl.abort(),3000);
      try{
        const response=await fetch(new URL('/pc-challenge',url),{cache:'no-store',credentials:'omit',redirect:'error',signal:ctrl.signal});
        if(response.ok&&rev===approval&&!session){await restore(true);return;}
      }catch{}finally{clearTimeout(timer);}
    }
  };
  if(native){
    const pair=$('pair');
    const ready=()=>{
      if(pair.hidden||session)return;
      if(validIp(window.__jxUSB)){
        $('pcIp').value=window.__jxUSB;
        $('pcRequest').click();
      }else $('scanLan').click();
    };
    const obs=new MutationObserver(()=>{if(!pair.hidden){obs.disconnect();ready();}});
    if(pair.hidden)obs.observe(pair,{attributes:true,attributeFilter:['hidden']});else ready();
  }
  async function gather(pc,desc){
    await pc.setLocalDescription(desc);
    if(pc.iceGatheringState!=='complete')await new Promise(resolve=>{
      const timer=setTimeout(resolve,4000);
      pc.onicegatheringstatechange=()=>{if(pc.iceGatheringState==='complete'){clearTimeout(timer);resolve();}};
    });
    if(!pc.localDescription.sdp.includes('a=candidate:'))throw Error('no-route');
    return pc.localDescription.sdp;
  }
  async function begin(){
    if(link||!session?.key||!desktop&&!offer)return;
    const id=desktop?Array.from(crypto.getRandomValues(new Uint8Array(16)),x=>x.toString(16).padStart(2,'0')).join(''):offer.id;
    let current;
    try{
      const pc=new RTCPeerConnection({iceServers:[]});
      current=link={pc,id,since:Date.now(),starting:true};owner=session;
      render();
      pc.onconnectionstatechange=()=>{if(current===link&&pc.connectionState==='failed')close();};
      if(desktop){
        say('در آیفون تب لپ‌تاپ را باز کن. دعوت دو دقیقه معتبر است.','Open Laptop on iPhone within two minutes.');
        current.sender=pc.addTransceiver('video',{direction:'sendonly'}).sender;
        channel(current,pc.createDataChannel('jx'));
      }else{
        say('در حال اتصال…','Connecting…');
        pc.ondatachannel=e=>{if(link===current)channel(current,e.channel);};
        pc.ontrack=e=>{
          if(link!==current)return;
          feed.srcObject=new MediaStream([e.track]);feed.hidden=!current.show;
        };
        await pc.setRemoteDescription({type:'offer',sdp:offer.sdp});
      }
      const sdp=await gather(pc,desktop?await pc.createOffer():await pc.createAnswer());
      if(current!==link)return;
      const result=await signal({id,sdp,action:desktop?'offer':'answer'});
      if(result.id!==id)throw Error();
      current.starting=false;
    }catch(error){
      if(link===current&&error.message==='no-route'){close();say('مرورگر مسیر محلی پیدا نکرد. شبکه، مجوز محلی و VPN را بررسی کن.','Browser found no local route. Check LAN permission and VPN.');return;}
      if(link===current){close();say('هر دو دستگاه را به اندروید ۰٫۲۱ متصل کن و دوباره تلاش کن.','Connect both devices to Android 0.21 and retry.');}
    }
  }
  $('connectWin').onclick=begin;
  $('endWin').onclick=()=>close();
  $('castWin').onclick=async()=>{
    const current=link;
    if(!open()||!desktop)return;
    if(current.stream)return endCapture();
    let stream;
    try{
      stream=await navigator.mediaDevices.getDisplayMedia({video:{width:{ideal:1920},height:{ideal:1080},frameRate:{ideal:24}},audio:false});
      if(current!==link)throw Error();
      const track=stream.getVideoTracks()[0];
      track.onended=()=>{if(current===link)endCapture();};
      await current.sender.replaceTrack(track);
      if(current!==link||track.readyState==='ended')throw Error();
      current.stream=stream;packet('view',true);
      $('castWin').textContent=label('پایان نمایش','Stop sharing');
    }catch{
      stream?.getTracks().forEach(t=>t.stop());
      if(current===link)hint('نمایش شروع نشد. اجازهٔ اشتراک را بررسی کن.','Screen capture could not start.');
    }
  };
  async function poll(){
    if(polling||!session?.key||!initialized||link?.starting||(!link&&(desktop||document.hidden)))return;
    const current=link,peer=session;
    if(owner&&peer!==owner){window.closeBridge();return;}
    if(current&&!open()&&Date.now()-current.since>(current.pc.remoteDescription?35000:120000)){
      close();say('مسیر مستقیم پیدا نشد. دسترسی شبکهٔ محلی، فایروال و VPN را بررسی کن.','No direct route. Check LAN permission, firewall and VPN.');return;
    }
    polling=true;
    try{
      const data=await signal({action:'poll',id:current?.id||'',linked:open()},peer);
      if(peer!==session||current!==link)return;
      if(current)current.last=Date.now();
      if(current&&data.id!==current.id){close(false);return;}
      if(!current){
        if(data.status==='off'){
          offer=null;
          try{hits=peer.name&&localStorage.getItem('jx-laptop')===peer.name?1:0;}catch{}
        }
        else if(['idle','waiting','connected'].includes(data.status)){
          hits=1;owner=peer;
          try{if(peer.name)localStorage.setItem('jx-laptop',peer.name);}catch{}
          offer=data.status==='waiting'&&data.sdp?data:null;
        }
        render();return;
      }
      if(desktop&&data.sdp&&!current.pc.remoteDescription){
        current.since=Date.now();
        await current.pc.setRemoteDescription({type:'answer',sdp:data.sdp});
      }
    }catch{
      if(current&&current===link&&Date.now()-(current.last||current.since)>16000)close(false);
    }finally{polling=false;}
  }
  render();
  setInterval(poll,2400);
  document.addEventListener('visibilitychange',()=>{if(!document.hidden)poll();});
})();
