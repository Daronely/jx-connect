'use strict';
// Set the page palette before styles, fonts and the application load.
(()=>{
  let mode='auto';
  try { mode=localStorage.getItem('jx-theme')||mode; } catch {}
  const dark=mode==='dark'||(mode==='auto'&&matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.classList.toggle('dark',dark);
  document.documentElement.style.colorScheme=dark?'dark':'light';
})();
