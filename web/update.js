'use strict';
(() => {
  const version = '0.20.0';
  const sw = navigator.serviceWorker;
  const status = $('updateStatus');
  let checking = false, loading = false, queued = false;
  function message(worker, command) {
    return new Promise((resolve,reject)=>{
      const channel = new MessageChannel();
      const timeout = setTimeout(()=>reject(Error()),12000);
      channel.port1.onmessage = event => {
        clearTimeout(timeout);
        channel.port1.close();
        if (event.data) resolve(event.data); else reject(Error());
      };
      worker.postMessage(command,[channel.port2]);
    });
  }
  async function activate(repair=false, knownVersion) {
    if (!sw.controller) return;
    const active = knownVersion || await message(sw.controller,repair ? 'repair' : 'version');
    if (!repair && active === version) return;
    if (loading) return;
    if (!$('preview').hidden || sending || $('draft').value || stream || $('approval').textContent || (session && (!remembered || (initialized && !repair)))) {
      status.textContent = tr('نسخه آماده است. پس از پایان کار، برنامه را دوباره باز کن.');
      return;
    }
    const guard = 'jx-reload-'+active;
    if (!repair && Date.now()-Number(sessionStorage.getItem(guard)) < 60000) return;
    sessionStorage.setItem(guard,String(Date.now()));
    loading = true;
    location.reload();
  }
  async function check(repair=false) {
    if (!sw) return;
    if (checking) { queued = queued || repair; return; }
    checking = true;
    status.textContent = tr('در حال بررسی…');
    const abort = new AbortController();
    const timeout = setTimeout(()=>abort.abort(),20000);
    try {
      // A slow first install must not block the manifest request.
      const wasControlled = !!sw.controller;
      const registration = sw.register('./sw.js',{updateViaCache:'none'}).then(async reg => {
        if (wasControlled && !reg.installing) await reg.update();
        return reg;
      }).catch(()=>null);
      const response = await fetch('./version.json?t='+Date.now(),{cache:'no-store',signal:abort.signal});
      if (!response.ok) throw Error();
      const latest = (await response.json()).version;
      status.textContent = latest === version ? tr('آخرین نسخه نصب است.') : tr('در انتظار فعال شدن نسخهٔ جدید…');
      if (repair || latest !== version) {
        const ready = await Promise.race([registration, new Promise(resolve=>{
          if (abort.signal.aborted) resolve(null);
          else abort.signal.addEventListener('abort',()=>resolve(null),{once:true});
        })]);
        if (!ready || !sw.controller) throw Error();
        if (latest !== version) {
          // register() can resolve while a replacement is still installing.
          while (!abort.signal.aborted) {
            if (ready.active?.state === 'activated' && sw.controller === ready.active) {
              const running = await message(ready.active,'version');
              if (running === latest) { await activate(false,running); return; }
            }
            await new Promise(resolve=>setTimeout(resolve,300));
          }
          throw Error();
        }
        await activate(repair);
      }
    } catch { status.textContent = tr('بررسی آنلاین ممکن نشد. نسخهٔ فعلی در دسترس است.'); }
    finally { clearTimeout(timeout); checking = false; if (queued) { queued = false; check(true); } }
  }
  if (!sw) {
    status.textContent = tr('به‌روزرسانی خودکار در این مرورگر پشتیبانی نمی‌شود.');
    $('repair').hidden = $('update').hidden = true;
    return;
  }
  $('update').onclick = () => check();
  $('repair').onclick = () => check(true);
  sw.addEventListener('message',e=>{
    if(e.source === sw.controller && e.data?.type==='jx-ready')activate().catch(()=>{});
  });
  sw.addEventListener('controllerchange',()=>activate().catch(()=>{}));
  document.addEventListener('visibilitychange',()=>{ if (!document.hidden) check(); });
  window.addEventListener('online',()=>check());
  check();
})();
