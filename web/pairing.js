'use strict';
// The private key never leaves IndexedDB. Bearers exist only in the open page.
const pairing = (() => {
  const scheme = {name:'RSASSA-PKCS1-v1_5',hash:'SHA-256'};
  const encode = bytes => btoa(String.fromCharCode(...new Uint8Array(bytes)));
  const validName = name => /^jx-[a-f0-9]{8}-[a-f0-9]{3}\.local$/.test(name);
  function store(action) {
    return new Promise((resolve,reject) => {
      const open = indexedDB.open('jx-devices',1);
      open.onupgradeneeded = () => open.result.createObjectStore('devices');
      open.onerror = () => reject(open.error);
      open.onsuccess = () => {
        const db = open.result;
        const tx = db.transaction('devices','readwrite');
        tx.onabort = () => reject(tx.error);
        try {
          const op = action(tx.objectStore('devices'));
          tx.oncomplete = () => resolve(op.result);
        } catch (e) { reject(e); }
        db.close();
      };
    });
  }
  async function call(url, path, signal, data, key) {
    const headers = key ? {Authorization:'Bearer '+key} : {};
    const response = await fetch(new URL(path,url),{method:data?'POST':'GET',headers,signal,
      credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer',
      body:data ? JSON.stringify(data) : undefined});
    if (!response.ok) throw Error(response.status === 403 ? 'revoked' : 'unavailable');
    return response.json();
  }
  async function enroll(active, name, signal, desktop=false) {
    if (!desktop && !validName(name)) throw Error();
    let device = await load();
    if (!device || device.name !== name) {
      const keys = await crypto.subtle.generateKey({...scheme,modulusLength:2048,
        publicExponent:new Uint8Array([1,0,1])},false,['sign','verify']);
      const spki = await crypto.subtle.exportKey('spki',keys.publicKey);
      const hash = new Uint8Array(await crypto.subtle.digest('SHA-256',spki));
      const code = Array.from(hash.slice(0,4),b=>b.toString(16).padStart(2,'0')).join('');
      device = {name,code,privateKey:keys.privateKey,publicKey:encode(spki),url:active.url};
    }
    if (signal.aborted) throw Error();
    const result = await call(active.url,desktop?'/pc-offer':'/pair',signal,{key:device.publicKey},active.key);
    if (!['pending','saved'].includes(result.status)) throw Error('occupied');
    if (signal.aborted) throw Error();
    if(desktop){
      if(!validName(result.name))throw Error();
      device.name=result.name;
      device.desktop=true;
    }
    await store(s=>s.put(device,'last'));
    return result.status === 'pending' ? device.code : '';
  }
  async function resume(device, signal) {
    const urls = [...new Set([device.url,device.previous||device.url,'https://'+device.name+':43871/inbox'])];
    for (let i=0; i<urls.length; i++) {
      const url = urls[i];
      const abort = new AbortController();
      const cancel = () => abort.abort();
      if (signal.aborted) throw Error();
      signal.addEventListener('abort',cancel);
      const timeout = setTimeout(cancel,4000);
      try {
        const {challenge} = await call(url,device.desktop?'/pc-challenge':'/challenge',abort.signal);
        const prefix = 'JX-Connect/v1|'+new URL(url).host+'|';
        if (!challenge.startsWith(prefix) || !/^[\w-]{43}$/.test(challenge.slice(prefix.length))) throw Error();
        const proof = await crypto.subtle.sign(scheme,device.privateKey,new TextEncoder().encode(challenge));
        const {key} = await call(url,device.desktop?'/pc-resume':'/resume',abort.signal,{challenge,signature:encode(proof)});
        if (!/^[\w-]{43}$/.test(key)) throw Error();
        return {url,key};
      } catch (e) {
        if (e.message === 'revoked' || i === urls.length-1) throw e;
      } finally {
        clearTimeout(timeout);
        signal.removeEventListener('abort',cancel);
      }
    }
  }
  function load() { return store(s=>s.get('last')); }
  async function rememberAddress(device,url) {
    await store(s=>{
      const op = s.get('last');
      op.onsuccess = () => {
        if (op.result && op.result.publicKey === device.publicKey) s.put({...op.result,url},'last');
      };
      return op;
    });
  }
  return {load,enroll,resume,rememberAddress,forget:()=>store(s=>s.delete('last'))};
})();
