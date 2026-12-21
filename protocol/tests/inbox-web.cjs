const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const html=fs.readFileSync('android/app/src/main/assets/inbox.html','utf8');
const script=html.match(/<script>([\s\S]*?)<\/script>/)[1];
(async()=>{
 for(const denied of [false,true]){
  const el=()=>({children:[],append(x){this.children.push(x)}});
  const main=el(),status=el();let done;
  const completion=new Promise(resolve=>done=resolve);
  vm.runInNewContext(script,{location:{hash:'#localtest'},history:{replaceState(){}},document:{querySelector:q=>q==='main'?main:status,createElement:el},fetch:async(url,params)=>{assert.equal(url,'/inbox');assert.equal(params.headers.Authorization,'Bearer localtest');return {ok:!denied,status:403,json:async()=>[{sender:'sample',date:123,body:'<script>test</script>'}]}},setTimeout:done});
  await completion;
  if(denied)assert.match(status.textContent,/QR/);else assert.equal(main.children[0].children[2].textContent,'<script>test</script>');
 }
 console.log('Safari inbox script: authorized rendering and denied access passed');
})()
