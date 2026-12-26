"""Hosted browser tests for Chromium and WebKit. All SMS, contacts and Android responses are synthetic."""
from pathlib import Path
from base64 import b64decode
from urllib.parse import parse_qs, urlsplit
import shutil
import os
import threading
import tempfile
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

from playwright.sync_api import sync_playwright, expect
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding


class Static(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


tools_seen=[]
projection=True

def phone(url, options):
    global public, resumes, projection
    headers = {}
    authority, path = urlsplit(url).netloc, urlsplit(url).path[1:]
    if move and authority.startswith('192.'):
        return None
    if path == 'screen-link':return {'data':dict(status='off')}
    if path == 'ping':
        assert not options.get('headers')
        return {'data':{'status':'pong'}}
    if path == 'challenge':
        data = {'challenge': 'JX-Connect/v1|' + authority + '|' + 'z'*43}
    elif path == 'resume':
        proof = options['body']
        public.verify(b64decode(proof['signature']), proof['challenge'].encode(), padding.PKCS1v15(), hashes.SHA256())
        if revoked:
            return {'status':403}
        resumes += 1
        data = {'key': 'b'*43}
    else:
        assert options['headers']['Authorization'] == 'Bearer ' + ('b' if resumes else 'a')*43
        if path=='tools':
            req=options['body']
            op=req['op']
            tools_seen.append(op)
            if op=='cameraStart':
                return {'data':dict(status='prompt')}
            if op=='camera':
                return {'data':dict(status='saved' if req['command']=='take' else 'live',rotation=90,jpeg='YQ==')}
            if op=='screen':
                projection=True
                return {'data':dict(status='prompt')}
            if op=='directory':
                return {'data':dict(status='ok',edit=True,more=False,rows=[dict(name='Demo',numbers=['+12025550123'],key='row')])}
            if op=='editContact':
                assert req['key']=='row' and req['name']=='Edited'
                return {'data':dict(status='ok')}
            if op=='touch':
                assert req['ticket']=='sample-frame' and 0<=req['x']<=1
                return {'data':dict(status='submitted')}
            if op=='lines':
                return {'data':dict(status='ok',lines=[dict(id='line1',label='SIM 1'),dict(id='line2',label='SIM 2')])}
            if op=='trash':
                assert req.get('id')=='0'
                return {'data':{'status':'cancelled'}}
            if op=='callControl':
                assert req.get('token')=='synthetic' and req.get('action')=='answer'
                return {'data':{'status':'submitted'}}
            if op=='browse':
                assert req['tree']=='folder'
                if deep_folders:
                    offset=req['offset']
                    if req.get('dir') in ('dir79','dir87'):
                        return {'data':dict(status='ok',depth=1,append=True,offset=0,more=False,rows=[])}
                    dirs=[dict(id=f'dir{i}',folder=True,name=f'Project {i}') for i in range(offset,min(offset+80,100))]
                    return {'data':dict(status='ok',depth=0,append=True,offset=offset,more=offset==0,rows=dirs)}
                if req.get('offset')==1:
                    return {'data':dict(status='ok',append=True,depth=1,offset=1,more=False,rows=[dict(id='na',name='unavailable.pdf',size=-1,folder=False,available=False)])}
                if req.get('dir')=='docs':
                    return {'data':dict(status='ok',append=True,depth=1,offset=0,more=True,rows=[dict(id='abc',name='example.txt',size=3,folder=False,available=True)])}
                root=req.get('dir') in ('root','up')
                return {'data':dict(status='ok',depth=0 if root else 1,offset=0,more=False,rows=[dict(id='docs',folder=True,name='Docs')] if root else [dict(id='abc',name='example.txt',size=3,folder=False,available=True),dict(id='na',name='unavailable.pdf',size=-1,folder=False,available=False)])}
            if op=='prepare':
                assert req['line']=='line2'
                assert req['number']=='+12025550123'
                return {'data':dict(status='ok',ticket='fake-ticket')}
            if op=='dial':
                assert req['ticket']=='fake-ticket'
                return {'data':dict(status='submitted')}
            if op=='frame':
                return {'data':dict(status='ok',ticket='sample-frame',jpeg='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=')}
            if op=='write':assert req['text']=='sample'
            return {'data':dict(status='ok',screen=projection,tree="folder",notes=True,androidClip="other text",text=req.get('text','test'),controls=True,flash=True,files=[dict(id='abc',name='example.txt',size=2),
                dict(id='lossless',name='studio.FLAC\u200e',size=2),
                dict(id='audio',name='demo',mime='audio/ogg',size=2,available=False)])}
        if path=='shared-file':
            assert parse_qs(urlsplit(url).query)['id']==['abc']
            return {'data':{}}
        if path=='device':
            return {'data':dict(status='ok',model='Mock Galaxy S25 Ultra 5G',android='16',battery=75,temperature=31,cores=8,free=1,total=2,ram=3,available=1)}
        if path=='audio':
            command=options.get('body') or {}
            if not audio_state['enabled']:
                return {'data':dict(status='off')}
            if command and audio_state['fail']:
                return {'status':503}
            blocked=bool(command and audio_state['blocked'])
            if not blocked:
                op=command.get('command')
                if op=='volume':
                    audio_commands.append(command)
                    volumes[command['stream']]=command['value']
                elif op=='mode':
                    audio_state['mode']=command['value']
                elif op in ('find','stop'):
                    audio_state['playing']=op=='find'
            return {'data':dict(status='blocked' if blocked else 'ok',mode=audio_state['mode'],
                                volumes=[dict(max=10,value=n) for n in volumes],playing=audio_state['playing'])}
        if path=='notices':
            return {'data':dict(status='ok',rows=[dict(id='x',app='Example',date=1234,title='Test',body='<b>plain</b>',clear=True,reply=True,read=False)])}
        if path=='notice-action':
            assert options['body']==dict(id='x',action='clear',text='')
            return {'data':dict(status='submitted')}
        if path=='history':
            return {'data':dict(status='ok',rows=[dict(type=3,date=1234,duration=0,name='Caller',number='+12025550123'),dict(type=2,date=2345,duration=464,name='Outbound'),dict(type=1,date=3456,duration=9,name='Inbound')])}
        if path == 'call':
            return {'data':{'status':call_status,'token':'synthetic' if call_status=='ringing' else None}}
        if path=='portrait':
            assert parse_qs(urlsplit(url).query)['id']==['contact-photo']
            return {'image':True}
        if path == 'gallery':
            offset = int(parse_qs(urlsplit(url).query)['offset'][0])
            assert parse_qs(urlsplit(url).query)['details']==['1']
            return {'data':[dict(id='0',video=True,trash=True) if i==0 else str(i) for i in range(offset, min(offset+48,144))]}
        if path == 'media':
            params = parse_qs(urlsplit(url).query)
            if params['id']==['0'] and 'thumb' not in params:return {'video':True}
            if 'thumb' in params:
                thumbs.append(int(params['id'][0]))
            return {'image': True}
        if path == 'reply':
            assert options['body']['sender']=='+12025550123'
            assert options['body']['id']=='contact'
            assert options['body']['sim']==102
            assert options['body']['text']=='synthetic draft'
            return {'data': {'status':'submitted'}}
        if path == 'pair':
            public = serialization.load_der_public_key(b64decode(options['body']['key']))
            data = {'status':'pending'}
        elif path == 'contacts':
            data = [{'photo':'contact-photo','name':'مخاطب آزمایشی', 'number':'+989120000000'}, {'name':'Fixture', 'number':'+12025550123'}]
        else:
            assert path == 'inbox'
            headers.update({'X-JX-Local':'jx-12345678-123.local','X-JX-Trusted':'yes' if approved else 'no',
                            'X-JX-Sims':'101:1,102:2','X-JX-Reply':'enabled','X-JX-Contacts':'enabled'})
            data = [
                {'sender':'+989120000000','id':'3','date':300,'body':'<b>synthetic</b>','sent':True},
                {'sender':'09120000000','id':'2','date':200,'body':'پیام آزمایشی','sent':False},
                {'sender':'09120000000','id':'1','date':100,'body':'شروع گفتگو','sent':False}
            ]
    return {'headers': headers,'data': data}


audio_commands, volumes = [], [5,5,5]
audio_state=dict(mode=2,playing=False,enabled=True,blocked=False,fail=False)
deep_folders = False
approved = False
thumbs, call_status = [], 'ringing'
public, resumes, move, revoked = None, 0, False, False
with tempfile.TemporaryDirectory() as temp, sync_playwright() as pw:
    root = Path(temp)/'connect'
    shutil.copytree('web',root)
    server = ThreadingHTTPServer(('127.0.0.1',0),partial(Static,directory=temp))
    threading.Thread(target=server.serve_forever,daemon=True).start()
    origin = 'http://127.0.0.1:'+str(server.server_port)
    if os.getenv('JX_BROWSER') == 'webkit':
        browser = pw.webkit.launch()
    else:
        browser = pw.chromium.launch(executable_path=shutil.which('chromium'),args=['--no-sandbox'])
    context = browser.new_context(viewport={'width':375,'height':667},has_touch=True)
    page = context.new_page()
    page.set_default_timeout(45000 if os.getenv('JX_BROWSER')=='webkit' else 20000)
    errors = []
    page.on('pageerror',lambda error: errors.append(str(error)))
    page.expose_function('mockPhone',phone)
    page.add_init_script("""
      const original = window.fetch;
      window.fetch = async (input, options) => {
        if (!String(input).startsWith('https://')) return original(input,options);
        const path=new URL(input).pathname;
        if(path==='/screen-link')window.unwantedDesktop=true;
        if(path==='/inbox' && window.dropInbox>0){window.dropInbox--;throw Error('offline');}
        if(path==='/notices' && window.dropNotice){window.dropNotice=false;throw Error('offline');}
        if(path==='/tools' && options.body){
          const req=JSON.parse(options.body);
          if(req.op==='browse'&&req.offset===80&&window.holdPage){
            window.holdPage=false;
            await new Promise(resolve=>window.releasePage=resolve);
          }
          if(req.op==='camera'){
            (window.cameraOps ||= []).push(req.command);
            if(window.dropFrame&&!req.command){window.dropFrame=false;throw Error('offline');}
          }
        }
        if(window.holdLink){
          window.holdLink=false;
          await new Promise(resolve=>window.releaseLink=resolve);
        }
        const result = await mockPhone(String(input),{headers:options.headers,body:options.body && JSON.parse(options.body)});
        if (!result) throw Error('unavailable');
        if (result.video) return new Response(new Blob([],{type:'video/mp4'}));
        if (result.image) {
          const canvas = document.createElement('canvas');
          canvas.width = 160;
          canvas.height = 100;
          const ctx = canvas.getContext('2d');
          ctx.fillStyle = '#0084bd';
          ctx.fillRect(0,0,120,100);
          return new Response(await new Promise(resolve=>canvas.toBlob(resolve)));
        }
        return new Response(JSON.stringify(result.data),{status:result.status || 200,headers:result.headers});
      };
    """)
    page.add_init_script('Object.defineProperty(navigator,"standalone",{value:true})')
    # Hold the first request beyond the deadline, even after abort, like a late response.
    page.add_init_script("""
      if(!sessionStorage.getItem('delayedOnce')){
        sessionStorage.setItem('delayedOnce','1');
        window.holdLink=true;
      }
    """)
    page.goto(origin+'/connect/#https://192.168.1.2:43871/#'+'a'*43)
    page.wait_for_function("typeof releaseLink==='function'")
    assert page.is_visible('#linking') and not page.is_visible('#hub')
    page.wait_for_timeout(8200)
    assert page.is_visible('#linking') and not page.is_visible('#rescan')
    page.wait_for_selector('#rescan',timeout=3500)
    assert not page.is_visible('#hub') and not page.is_visible('#linking')
    page.evaluate("releaseLink()")
    page.wait_for_timeout(250)
    assert page.is_visible('#retry') and not page.is_visible('#hub')
    page.click('#retry')
    page.wait_for_selector('#hub.ready')
    page.locator('#deviceName',has_text='Mock').wait_for()
    page.evaluate('document.fonts.ready')
    for width,height in [(320,568),(667,375),(375,667)]:
        page.set_viewport_size(dict(width=width,height=height))
        page.evaluate('new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(()=>resolve())))')
        assert page.evaluate('''() => {
            const title=$('deviceName'), box=title.getBoundingClientRect();
            const style=getComputedStyle(title);
            return box.top>=$('live').getBoundingClientRect().bottom-1 &&
                box.bottom<=$('refreshPhone').getBoundingClientRect().top+1 &&
                $('inbox').scrollWidth<=$('inbox').clientWidth+1 &&
                title.scrollWidth<=title.clientWidth+1 &&
                (innerWidth!==375 || (parseFloat(style.fontSize)<21 && box.height<parseFloat(style.lineHeight)+1));
        }''')
    if os.getenv('JX_BROWSER')!='webkit':
        # Test a long press followed by a real touch scroll, not a DOM scrollTop write.
        cdp=context.new_cdp_session(page)
        def pan_on_button(container,button,dy):
            page.set_viewport_size({'width':375,'height':515})
            page.wait_for_timeout(420)
            box=page.locator(button).bounding_box()
            x,y=box['x']+box['width']/2,box['y']+box['height']/2
            def finger(phase,top):
                cdp.send('Input.dispatchTouchEvent',dict(type='touch'+phase,
                    touchPoints=[] if phase=='End' else [dict(x=x,y=top)]))
            def scroll():
                return page.locator(container).evaluate('el=>el.scrollTop')
            start=scroll()
            assert 0<y<515 and 0<y+dy<515,(button,y,dy)
            finger('Start',y)
            page.wait_for_timeout(550)
            for i in range(1,13):
                finger('Move',y+dy*i/12)
            finger('End',y+dy)
            page.wait_for_timeout(400)
            assert (start-scroll())*dy>0 and page.is_visible(container),(button,start,scroll())
        pan_on_button('#hub','#smsApp',-140)
        pan_on_button('#hub','#photos',140)
        page.set_viewport_size({'width':375,'height':667})
    assert not page.evaluate('''[...document.querySelectorAll('use[href^="#"]')].some(node =>
        !document.getElementById(node.getAttribute('href').slice(1)))''')
    page.evaluate("window.dispatchEvent(new Event('offline'))")
    assert page.is_visible('#device .signal line') and 'قطع' in page.inner_text('#live')
    page.click('#refreshPhone')
    page.wait_for_selector('#device .signal line',state='hidden')
    assert not page.is_visible('#panelBack')
    page.click('#device')
    page.wait_for_selector('#locate')
    assert page.locator('#power').get_attribute('value')=='75'
    assert page.get_attribute('#batteryFill','width')=='64.5'
    assert page.locator('#ringer button svg:first-child').count()==3
    assert 'گزارش نمی‌شود' in page.inner_text('#stats')
    # The SVG is physically left of the text in both directions.
    def check_device_layout():
        assert page.evaluate("""() => {
            const labels = document.querySelectorAll('#stats .metric span,.streamLabel');
            return labels.length===9 && [...labels].every(node=>{
                const icon=node.querySelector('svg').getBoundingClientRect();
                const name=node.querySelector('bdi').getBoundingClientRect();
                return icon.width>0 && icon.right<name.left && name.right<=innerWidth;
            }) && $('accessPanel').scrollWidth<=$('accessPanel').clientWidth+1;
        }""")
    check_device_layout()
    modes=page.locator('#ringer button')
    def selected_mode(index):
        expect(modes.nth(index)).to_have_attribute('aria-pressed','true')
        expect(page.locator('#ringer [aria-pressed=true]')).to_have_count(1)
        expect(modes.nth(index)).to_be_enabled()
    selected_mode(2)
    for mode in [1,0,2]:
        modes.nth(mode).click()
        selected_mode(mode)
        assert audio_state['mode']==mode
    audio_state['blocked']=True
    modes.first.click()
    expect(page.locator('#soundInfo')).to_contain_text('تأیید نشد')
    selected_mode(2)
    audio_state['blocked']=False
    audio_state['enabled']=False
    page.click('#panelSync')
    expect(page.locator('#mix')).to_be_hidden()
    audio_state['enabled']=True
    page.click('#panelSync')
    expect(page.locator('#mix')).to_be_visible()
    expect(page.locator('#soundInfo')).to_contain_text('۱۵')
    # Drag across each stream. A poll during the gesture must not roll back
    # the thumb, post a command early, or trigger the swipe-back handler.
    for stream in range(3):
        track=page.locator('.volumeTrack').nth(stream)
        track.scroll_into_view_if_needed()
        box=track.bounding_box()
        x,y=box['x'],box['y']+box['height']/2
        slider=track.locator('input')
        page.mouse.move(x+18,y)
        page.mouse.down()
        page.mouse.move(x+box['width']-12,y,steps=6)
        page.evaluate('window.syncPhone()')
        assert slider.input_value()=='10' and len(audio_commands)==stream
        page.mouse.up()
        expect(slider).to_be_enabled()
        assert audio_commands[stream]==dict(command='volume',stream=stream,value=10)
        assert page.is_visible('#locate')
    # A cancelled drag and a failed write must preserve the last confirmed level.
    first=page.locator('.volumeTrack').first
    slider=first.locator('input')
    if os.getenv('JX_BROWSER')!='webkit':
        first.scroll_into_view_if_needed()
        box=first.bounding_box()
        for phase,fraction in [('Start',.85),('Move',.32),('Cancel',None)]:
            points=[] if fraction is None else [dict(x=box['x']+fraction*box['width'],y=box['y']+24)]
            cdp.send('Input.dispatchTouchEvent',dict(type='touch'+phase,touchPoints=points))
        expect(slider).to_have_value('10')
        assert len(audio_commands)==3
        page.set_viewport_size(dict(width=375,height=515))
        first.evaluate("el=>el.scrollIntoView({block:'center'})")
        pan_on_button('#accessPanel','#levels .volumeRow:first-child .volumeTrack',-120)
        assert len(audio_commands)==3
        expect(slider).to_have_value('10')
        page.set_viewport_size(dict(width=375,height=667))
    slider.focus()
    for value in [9,8]:
        page.keyboard.press('ArrowLeft')
        expect(slider).to_have_value(str(value))
        expect(slider).to_be_enabled()
        expect(slider).to_be_focused()
        assert volumes[0]==value
    page.keyboard.press('End')
    expect(slider).to_be_enabled()
    expect(slider).to_have_value('10')
    audio_state['fail']=True
    first.click()
    expect(page.locator('#soundInfo')).to_contain_text('نامشخص')
    expect(slider).to_have_value('10')
    assert first.evaluate('el=>el.style.getPropertyValue("--ratio")')=='1'
    audio_state['fail']=False
    page.click('#locate')
    page.locator('#locate',has_text='قطع').wait_for()
    assert audio_state['playing']
    page.click('#locate')
    expect(page.locator('#locate')).to_contain_text('پخش')
    assert not audio_state['playing']
    # Keep a write pending during navigation and return it after reopening.
    # It must neither lock the new controls nor overwrite the current mode.
    page.evaluate("""() => {
        const original=window.fetch;
        window.fetch=(url,options)=>{
            if (String(url).endsWith('/audio') && options?.method==='POST') {
                window.fetch=original;
                return new Promise(resolve=>window.releaseAudio=()=>resolve(new Response(JSON.stringify({
                    status:'ok',mode:0,playing:true,volumes:[{max:10,value:1}]
                }))));
            }
            return original(url,options);
        };
    }""")
    modes.first.click()
    expect(modes.first).to_be_disabled()
    page.click('#panelBack')
    page.click('#device')
    page.wait_for_selector('#locate')
    selected_mode(2)
    page.evaluate('window.releaseAudio()')
    expect(slider).to_have_value('10')
    selected_mode(2)
    expect(page.locator('#locate')).to_contain_text('پخش')
    def swipe_panel(start,end):
        page.locator('#accessPanel').evaluate('''(el,[start,end])=>{
            for(const [type,x] of [['touchstart',start],['touchend',end]]){
                const event=new Event(type,{bubbles:true});
                event.touches=event.changedTouches=[{clientX:x,clientY:100}];
                el.dispatchEvent(event);
            }
        }''',[start,end])
    page.click('#torchOn')
    page.locator('#toolsInfo',has_text='ثبت شد').wait_for()
    assert 'torch' in tools_seen
    page.click('#viewScreen')
    page.wait_for_selector('#castFrame')
    page.click('#viewScreen')
    assert not page.is_visible('#castFrame')
    projection=False
    page.evaluate("window.syncPhone()")
    page.click('#requestScreen')
    page.wait_for_selector('#castFrame')
    page.click('#expandScreen')
    page.wait_for_selector('#accessPanel.cinema #castFrame')
    page.click('#touchSwitch')
    page.click('#castFrame')
    page.wait_for_timeout(300)
    assert tools_seen.count('touch')==1
    page.click('#expandScreen')
    page.click('#startLens')
    page.wait_for_selector('#snap')
    page.evaluate("window.dropFrame=true")
    expect(page.locator("#snap")).to_be_disabled()
    expect(page.locator("#snap")).to_be_enabled()
    assert not page.evaluate("window.dropFrame")
    assert 'stop' not in page.evaluate('window.cameraOps')
    page.click('#snap')
    expect(page.locator('#lensState')).to_contain_text('ذخیره')
    assert page.evaluate('window.cameraOps').count('take')==1
    page.click('#stopLens')
    page.click('#panelBack')
    page.click('#notesApp')
    page.wait_for_selector('#clipFiles .fileDownload')
    page.fill('#noteText','sample')
    page.locator('#noteState',has_text='ذخیره شد').wait_for()
    assert tools_seen.count('write')==1
    page.evaluate('''Object.defineProperty(navigator,'clipboard',{configurable:true,value:{
        writeText:async value=>{window.testCopy=value}
    }})''')
    page.click('#noteCopy')
    page.wait_for_selector('#noteCopy.copied')
    assert page.evaluate('testCopy')=='sample'
    assert page.get_attribute('#noteCopy use','href')=='#tick'
    page.click('#clipTab')
    expect(page.locator('#clipValue')).to_have_text('other text')
    page.click('#copyAndroid')
    assert page.evaluate('testCopy')=='other text'
    page.click('#sharedTab')
    page.evaluate('delete navigator.clipboard')
    page.click('#panelBack')
    page.click('#filesApp')
    page.wait_for_selector('#folderRows .fileRow')
    page.evaluate("async()=>{window.dropInbox=2;await refresh();await refresh();await refresh()}")
    assert page.is_visible('#filesPanel') and not page.evaluate('!!window.unwantedDesktop')
    page.wait_for_selector('#sharedFiles .music')
    assert page.locator('#sharedFiles .music').count()==2
    assert page.locator('#sharedFiles .playTrack').count()==1
    assert page.locator('#sharedFiles .fileDownload').last.is_disabled()
    page.click('#folderRows .fileRow')
    page.locator('#folderRows',has_text='example.txt').wait_for()
    page.wait_for_selector('#folderRows .pdf')
    assert page.locator('#folderRows .fileRow').count()==2
    assert page.locator('#folderRows .fileDownload').last.is_disabled()
    for root in ['#folderRows','#sharedFiles']:
        button=page.locator(root+' .fileDownload').first
        expect(button).to_have_accessible_name('دانلود example.txt')
        assert button.locator('use').get_attribute('href')=='#downloadIcon'
    page.once('dialog',lambda dialog:dialog.dismiss())
    page.get_by_text('example.txt',exact=True).first.click()
    assert not page.inner_text('#folderRows .fileRow:first-child .downloadState')
    # The folder listed a three-byte file. Reject the shorter response and restore retry.
    page.once('dialog',lambda dialog:dialog.accept())
    retry=page.locator('#folderRows .fileDownload').first
    retry.click()
    expect(page.locator('#folderRows .downloadState').first).to_contain_text('ناموفق')
    expect(retry).to_be_enabled()
    assert retry.locator('use').get_attribute('href')=='#downloadIcon'
    page.click('#panelBack')
    page.locator('#folderRows',has_text='Docs').wait_for()
    page.click('#folderRows .fileRow')
    page.wait_for_selector('#folderRows .pdf')
    page.click('#folderUp')
    page.locator('#folderRows',has_text='Docs').wait_for()
    if os.getenv('JX_BROWSER')!='webkit':
        page.once('dialog',lambda dialog:dialog.accept())
        with page.expect_download() as downloading:
            page.locator('#sharedFiles .fileDownload').first.click()
        assert downloading.value.suggested_filename=='example.txt'
        assert downloading.value.path().read_bytes()==b'{}'
        assert page.get_attribute('#sharedFiles .fileDownload use','href')=='#tick'
        expect(page.locator('#sharedFiles .downloadState').first).to_have_text('دریافت شد')
    page.locator('#panelBack').scroll_into_view_if_needed()
    swipe_panel(220,60)
    assert page.is_visible('#panelBack')
    swipe_panel(60,220)
    assert not page.is_visible('#panelBack')
    deep_folders=True
    page.evaluate('window.holdPage=true')
    page.click('#filesApp')
    page.wait_for_selector('[data-folder=dir79]')
    page.locator('#accessPanel').evaluate('el=>el.scrollTop=el.scrollHeight')
    for _ in range(40):
        if page.evaluate("typeof window.releasePage==='function'"):break
        page.wait_for_timeout(100)
    page.click('[data-folder=dir79]')
    page.evaluate("window.releasePage()")
    page.wait_for_selector('#folderUp')
    assert 'Project 79' in page.inner_text('#folderPath')
    page.click('#folderUp')
    page.wait_for_selector('[data-folder=dir79]')
    page.click('#panelBack')
    deep_folders=True
    page.click('#filesApp')
    page.wait_for_selector('[data-folder=dir79]')
    page.locator('#accessPanel').evaluate('el=>el.scrollTop=el.scrollHeight')
    page.wait_for_selector('[data-folder=dir87]')
    page.locator('[data-folder=dir87]').evaluate('el=>el.scrollIntoView({block:"center"})')
    top=page.evaluate("$('accessPanel').scrollTop")
    # Let WebKit commit the scrolled layer before hit testing.
    page.wait_for_timeout(360)
    assert top>5000
    page.click('[data-folder=dir87]')
    page.wait_for_selector('#folderUp')
    swipe_panel(60,220)
    page.wait_for_selector('[data-folder=dir87]')
    assert abs(top-page.evaluate("$('accessPanel').scrollTop"))<2
    page.click('#panelBack')
    deep_folders=False
    page.evaluate('window.dropNotice=true')
    page.click('#noticeApp')
    page.wait_for_selector('.alertItem')
    assert '<b>plain</b>' in page.inner_text('#alertsList')
    assert not page.locator('.alertItem p b').count()
    page.once('dialog',lambda dialog:dialog.accept())
    page.get_by_text('پاک کردن',exact=True).click()
    page.locator('#alertsList').get_by_text('درخواست ثبت شد').wait_for()
    page.click('#panelBack')
    page.click('#smsApp')
    page.wait_for_selector('.row')
    assert not page.evaluate('location.hash || localStorage.length')
    assert '<b>synthetic</b>' in page.inner_text('.row')
    page.click('#goHome')
    # A slow history fetch stays local and a stale request cannot hide its replacement.
    page.evaluate("""() => {
        const original=window.fetch;
        window.historyQueue=[];
        window.fetch=async (url,opts)=>{
          if(String(url).endsWith('/history'))await new Promise(resolve=>historyQueue.push(resolve));
          return original(url,opts);
        };
        window.resumeHistory=()=>{window.fetch=original;historyQueue.shift()();};
    }""")
    page.click('#callApp')
    page.wait_for_selector('#historyState.waiting')
    page.click('#callBack')
    page.click('#callApp')
    page.wait_for_selector('#historyState.waiting')
    page.evaluate("historyQueue.shift()()")
    page.wait_for_timeout(150)
    assert page.is_visible('#historyState.waiting')
    page.evaluate("resumeHistory()")
    page.wait_for_selector('#callHistory .missed')
    assert not page.is_visible('#historyState.waiting')
    expect(page.locator('.callItem.outgoing')).to_contain_text('۷ دقیقه ۴۴ ثانیه')
    expect(page.locator('#callHistory .missed')).to_contain_text('Fixture')
    tabs=page.locator('#callTabs').bounding_box()
    for start,end,pane in [(7,3,'peoplePane'),(3,7,'recentsPane')]:
        y=tabs['y']+tabs['height']/2
        x1=tabs['x']+tabs['width']*start/8
        x2=tabs['x']+tabs['width']*end/8
        if os.getenv('JX_BROWSER')=='webkit':
            page.mouse.move(x1,y)
            page.mouse.down()
            page.mouse.move(x2,y,steps=10)
            page.mouse.up()
        else:
            # Touch has implicit pointer capture on the originating button.
            cdp.send('Input.dispatchTouchEvent',dict(type='touchStart',touchPoints=[dict(x=x1,y=y)]))
            for i in range(1,11):
                cdp.send('Input.dispatchTouchEvent',dict(type='touchMove',touchPoints=[dict(x=x1+(x2-x1)*i/10,y=y)]))
            cdp.send('Input.dispatchTouchEvent',dict(type='touchEnd',touchPoints=[]))
        expect(page.locator('#'+pane)).to_be_visible()
        assert abs(page.locator('#callTabs').bounding_box()['y']-tabs['y'])<2
    page.click('[data-page=peoplePane]')
    page.click('#bookOpen')
    page.click('#bookRows button')
    page.fill('#editName','Edited')
    page.once('dialog',lambda d:d.accept())
    page.click('#contactEditor button[type=submit]')
    page.wait_for_selector('#contactEditor',state='hidden')
    assert tools_seen.count('editContact')==1
    page.click('#bookClose')
    page.click('[data-page=recentsPane]')
    page.click('#callHistory .missed')
    page.wait_for_selector('#voiceLine')
    page.click('#dialSubmit')
    expect(page.locator('#dialResult')).to_contain_text('خط تماس')
    assert 'prepare' not in tools_seen
    page.fill('#dialNumber','202')
    page.click('#suggestions button')
    page.select_option('#voiceLine','line2')
    assert page.input_value('#dialNumber')=='+12025550123'
    call_button=page.locator('#dialSubmit').bounding_box()
    assert call_button['y']+call_button['height']<=667
    for sound in ['#mute','#soundOn']:
        page.click('#dialSound')
        for switch in ['#sound','#dialSound']:
            assert page.get_attribute(switch+' use','href')==sound
    page.click('#eraseKey')
    page.click('#dialGrid button:nth-child(3)')
    page.once('dialog',lambda dialog:dialog.dismiss())
    page.click('#dialSubmit')
    page.wait_for_selector('#dialSubmit:enabled')
    assert 'dial' not in tools_seen
    page.click('[data-page=peoplePane]')
    page.fill('#callSearch','Fixture')
    page.click('#callPeople .personLine')
    page.select_option('#voiceLine','line2')
    page.once('dialog',lambda dialog:dialog.accept())
    page.click('#dialSubmit')
    page.locator('#dialFeedback',has_text='سپرده').wait_for()
    assert page.get_attribute('#dialResult','data-state')=='done'
    assert page.is_visible('#activePane')
    page.click('[data-page=dialPane]')
    assert page.input_value('#voiceLine')=='line2'
    if os.getenv('JX_BROWSER')!='webkit':
        pan_on_button('#callsPage','#dialGrid button:nth-child(5)',-140)
        pan_on_button('#callsPage','#dialGrid button:nth-child(5)',140)
        assert page.input_value('#dialNumber')=='+12025550123'
        page.set_viewport_size({'width':375,'height':667})
    assert tools_seen.count('dial')==1
    page.click('[data-page=recentsPane]')
    page.check('#listen')
    page.wait_for_selector('#ring')
    page.once('dialog',lambda d:d.accept())
    page.click('[data-page=activePane]')
    page.locator('#callActions button').first.click()
    expect(page.locator('#controlResult')).to_contain_text('ارسال شد')
    assert tools_seen.count('callControl')==1
    page.click('[data-page=recentsPane]')
    page.evaluate('pollCalls()')
    assert page.locator('#recent li').count() == 1
    call_status = 'idle'
    page.wait_for_selector('#ring',state='hidden')
    call_status = 'ringing'
    page.wait_for_selector('#recent li:nth-child(2)')
    page.uncheck('#listen')
    page.click('#callBack')
    page.click('#photos')
    page.wait_for_selector('#tiles img')
    expect(page.locator('#tiles img')).to_have_count(page.locator('#tiles button').count())
    assert 0 < len(thumbs) <= 18 and max(thumbs)<18, thumbs
    page.locator('#tiles .videoTile').click()
    page.wait_for_selector('#trashMedia')
    page.once('dialog',lambda dialog:dialog.accept())
    page.click('#trashMedia')
    expect(page.locator('#progress')).to_contain_text('لغو')
    assert tools_seen.count('trash')==1
    page.click('#leave')
    page.wait_for_selector('#tiles img')
    for loaded in ['۹۶','۱۴۴']:
        page.eval_on_selector('#tiles','node=>node.scrollTop=node.scrollHeight')
        expect(page.locator('#progress')).to_contain_text(loaded)
    page.eval_on_selector('#tiles','node=>node.scrollTop=node.scrollHeight')
    page.wait_for_selector('#tiles button:last-child img')
    expect(page.locator('#progress')).to_have_text('۱۴۴ مورد')
    page.evaluate('''() => {
      const tiles = Array.from(document.querySelectorAll("#tiles button"),b=>b.getBoundingClientRect());
      if (tiles.length > 18 || !tiles.length) throw Error("unbounded gallery");
      for (let i=0;i<tiles.length;i++) for (const b of tiles.slice(i+1)) {
        const a=tiles[i];
        if (a.right>b.left && b.right>a.left && a.bottom>b.top && b.bottom>a.top) throw Error("overlap");
      }
    }''')
    before = page.eval_on_selector('#tiles','el=>el.scrollTop')
    page.locator('#tiles button').last.click()
    page.wait_for_selector('#preview .tools')
    assert page.get_attribute('#preview a:visible','href').startswith('blob:')
    assert page.get_attribute('canvas.photoLight','width')=='42'
    image = page.locator('#preview img')
    width = image.bounding_box()['width']
    page.touchscreen.tap(188,260)
    page.touchscreen.tap(188,260)
    assert image.bounding_box()['width'] > width
    page.click('[aria-label="بازنشانی تصویر"]')
    page.click('[aria-label="بزرگ‌نمایی"]')
    assert image.bounding_box()['width'] > width
    page.click('[aria-label="کوچک‌نمایی"]')
    page.click('[aria-label="چرخش ۹۰ درجه"]')
    page.wait_for_selector('#preview a[download$="-edit.png"]:visible')
    assert page.eval_on_selector('#preview a[download$="-edit.png"]','''async el=>{
       const img=new Image();img.src=el.href;await img.decode();
       return [img.naturalWidth,img.naturalHeight];
    }''') == [100,160]
    page.click('#leave')
    assert not page.locator('canvas.photoLight').count()
    assert abs(page.eval_on_selector('#tiles','el=>el.scrollTop')-before)<2
    page.click('#leave')
    assert not page.locator('#tiles button').count()
    page.click('#remember')
    page.locator('#approval').wait_for(state='visible')
    assert public
    approved = True
    page.evaluate('navigator.serviceWorker.ready.then(()=>true)')
    move = True
    page.reload()
    page.wait_for_selector('#hub.ready')
    page.click('#smsApp')
    page.wait_for_selector('.row')
    page.evaluate('''() => {
      const fixture=rows;
      rows=Array.from({length:200},(_,i)=>({...fixture[0],sender:String(1000000000+i),id:String(i)}));
      render();
      const list=$('messages');
      list.scrollTop=500;
      if(list.scrollTop<400)throw Error('scroll locked after reload');
      render();
      if(list.scrollTop<400)throw Error('refresh changed position');
      list.scrollTop=list.scrollHeight;
      const end=list.scrollTop;
      list.scrollTop-=300;
      fitViewport();
      render();
      if(list.scrollTop>end-295)throw Error('stuck at the bottom');
      rows=fixture;render();
    }''')
    assert resumes and page.evaluate('remembered.privateKey.extractable === false')
    page.click('#new')
    page.locator('#contacts').get_by_text('مخاطب آزمایشی',exact=True).wait_for()
    page.click('#numbers')
    for digit in '0912':
        page.locator('#pad').get_by_text(digit,exact=True).first.click()
    assert page.locator('#contacts button').count() == 1
    page.click('#contacts button')
    assert not page.is_visible('#veil')
    assert page.locator('article p').all_text_contents() == ['شروع گفتگو','پیام آزمایشی','<b>synthetic</b>']
    assert page.locator('article.sent').count() == 1
    assert page.locator('#draft').bounding_box()['y'] > page.locator('article').last.bounding_box()['y']
    # A tall bubble must scroll naturally, even after pulling past both ends.
    page.evaluate("""() => {
        // Keep the five-second inbox poll from replacing this temporary tall row mid-gesture.
        clearTimeout(timer);
        if(request){request.abort();request=null;}
        window.savedRows=rows;
        rows=[{...rows[1],body:'پیام بلند '.repeat(750)}];
        render();
        $('messages').scrollTop=0;
    }""")
    if os.getenv('JX_BROWSER')!='webkit':
        def pan_message(delta):
            box=page.locator('#messages').bounding_box()
            y=box['y']+box['height']/2-delta/2
            for i in range(13):
                cdp.send('Input.dispatchTouchEvent',dict(type='touchStart' if not i else 'touchMove',
                    touchPoints=[dict(x=125,y=y+delta*i/12)]))
            page.wait_for_timeout(100)
            cdp.send('Input.dispatchTouchEvent',dict(type='touchEnd',touchPoints=[]))
            page.wait_for_timeout(200)
        pan_message(150)
        pan_message(-150)
        assert page.evaluate("$('messages').scrollTop>50 && !window.scrollY")
        page.evaluate("$('messages').scrollTop=$('messages').scrollHeight")
        pan_message(-150)
        pan_message(150)
        assert page.evaluate("""() => {
            const m=$('messages');
            return m.scrollHeight-m.scrollTop-m.clientHeight>50 && !window.scrollY;
        }""")
    # Pressing a tall message must not jump to its top when the sheet opens or closes.
    page.evaluate("$('messages').scrollTop=680")
    page.wait_for_timeout(300)
    position=page.evaluate("$('messages').scrollTop")
    bubble=page.locator('article').first.bounding_box()
    page.mouse.move(bubble['x']+bubble['width']/2,280)
    page.mouse.down()
    page.wait_for_selector('#actions',timeout=2500)
    page.mouse.up()
    assert abs(position-page.evaluate("$('messages').scrollTop"))<2
    page.click('#closeAction')
    page.wait_for_selector('#veil',state='hidden')
    assert abs(position-page.evaluate("$('messages').scrollTop"))<2
    page.evaluate("""() => {
        const list=$('messages');
        list.scrollTop=list.scrollHeight-list.clientHeight-7;
        const before=list.scrollTop;
        Object.defineProperty(visualViewport,'offsetTop',{value:80,configurable:true});
        fitViewport();
        delete visualViewport.offsetTop;
        if(list.scrollTop!==before || $('inbox').getBoundingClientRect().top!==0)
          throw Error('viewport bounce moved the chat');
        rows=window.savedRows;delete window.savedRows;render();
    }""")
    # Simulate iOS keyboard resize and pan independently of the layout viewport.
    page.evaluate("""async () => {
      const draft=$('draft'), list=$('messages'), view=visualViewport;
      const frame=()=>new Promise(done=>requestAnimationFrame(()=>requestAnimationFrame(done)));
      const original=rows;
      rows=Array.from({length:36},(_,i)=>({...original[1],id:String(i)}));
      render();
      list.scrollTop=list.scrollHeight;
      draft.focus();
      await frame();
      async function keyboard(height,offset) {
        Object.defineProperties(view,{height:{configurable:true,value:height},
          offsetTop:{configurable:true,value:offset}});
        view.dispatchEvent(new Event('resize'));
        view.dispatchEvent(new Event('scroll'));
        await frame();
        const header=$('inbox').querySelector('header').getBoundingClientRect();
        const bottom=$('composer').getBoundingClientRect().bottom;
        if(Math.abs(header.top-offset)>1 || bottom>offset+height+1 ||
           bottom<offset+height-12 || list.clientHeight<30)
          throw Error('keyboard bounds '+[height,offset,header.top,bottom,list.clientHeight]);
      }
      await keyboard(620,34);
      await keyboard(362,165);
      draft.value='پیام آزمایشی\\n'.repeat(7);
      draft.dispatchEvent(new Event('input'));
      await keyboard(317,211);
      if(list.scrollHeight-list.scrollTop-list.clientHeight>2)throw Error('lost latest message');
      list.scrollTop=100;
      await keyboard(295,192);
      if(Math.abs(list.scrollTop-100)>2)throw Error('jumped away from reading position');
      await keyboard(185,110);
      if(!draft.value.includes('آزمایشی'))throw Error('lost draft');
      draft.value='';
      draft.dispatchEvent(new Event('input'));
      draft.blur();
      delete view.height;
      delete view.offsetTop;
      view.dispatchEvent(new Event('resize'));
      await frame();
      if(document.documentElement.classList.contains('editingMessage') ||
         $('inbox').classList.contains('shortChat'))throw Error('keyboard layout did not reset');
      rows=original;
      render();
      timer=setTimeout(refresh,5000);
    }""")
    page.evaluate('''() => {
        const node = document.getElementById("messages");
        function touch(type,x,y) {
          const event=new Event(type,{bubbles:true});
          event.touches=event.changedTouches=[{clientX:x,clientY:y}];
          node.dispatchEvent(event);
        }
        touch('touchstart',300,300); touch('touchend',260,90);
        if (!document.getElementById('inbox').classList.contains('conversation')) throw Error('vertical swipe');
        touch('touchstart',300,300); touch('touchend',70,310);
        if (!document.getElementById('inbox').classList.contains('conversation')) throw Error('left swipe');
        touch('touchstart',70,300); touch('touchend',300,310);
    }''')
    page.locator('.row').first.wait_for()
    expect(page.locator('.row b')).to_have_text('مخاطب آزمایشی')
    page.fill('#query','آزمایشی')
    page.click('.row')
    assert not page.is_visible('#msgPrefs')
    page.evaluate('''() => {
      const original=rows;
      rows=[{sender:thread,body:'رمز یکبار مصرف ۱۲۳۴۵۶',date:100,id:'fixture-code',sent:false}];
      render();
      if(document.querySelectorAll('.localCopy').length!==1)throw Error('Missing local copy');
      rows[0].body='سفارش ۱۲۳۴۵۶';
      render();
      if(document.querySelector('.localCopy'))throw Error('Unrelated number');
      rows=original;render();
    }''')
    page.click('#identity')
    page.fill('#nickname','نام تازه')
    expect(page.locator('#profileName')).to_have_text('نام تازه')
    page.wait_for_selector('#profileAvatar .avatar img')
    page.click('#saveName')
    expect(page.locator('#heading')).to_have_text('نام تازه')
    page.locator('article').first.click(delay=620)
    page.click('#hideItem')
    expect(page.locator('article')).to_have_count(2)
    page.click('#back')
    page.click('#cancelQuery')
    expect(page.locator('.row b')).to_have_text('نام تازه')
    page.click('#msgPrefs')
    page.uncheck('#showText')
    assert not page.locator('.preview span').count()
    page.fill('#textSize','21')
    page.click('#msgDone')
    page.click('#goHome')
    page.click('#preferences')
    page.locator('#settings').wait_for()
    page.click('[data-lang=en]')
    assert page.locator('html').get_attribute('dir')=='ltr'
    assert 'Language' in page.inner_text('#settings')
    page.click('[data-mode=dark]')
    page.click('#done')
    page.click('#device')
    page.wait_for_selector('#locate')
    check_device_layout()
    assert page.get_attribute('#levels input','aria-label')=='Media'
    assert modes.nth(2).evaluate("el=>getComputedStyle(el).backgroundImage.includes('gradient')")
    page.click('#panelBack')
    page.click('#preferences')
    page.click('[data-lang=fa]')
    assert page.locator('html').get_attribute('dir')=='rtl'
    page.click('[data-mode=dark]')
    assert page.evaluate('document.documentElement.classList.contains("dark")')
    page.set_input_files('#wallFile','web/icon.png')
    page.wait_for_selector('#clearWall')
    page.click('#clearWall')
    page.click('[data-mode=light]')
    preview = page.locator('#glassSample .glass')
    old = preview.evaluate('(el)=>getComputedStyle(el).backgroundColor')
    for key in ['alpha','blur']:
        slider=page.locator('#'+key)
        slider.scroll_into_view_if_needed()
        box=slider.bounding_box()
        y=box['y']+box['height']/2
        for direction in [1,-1]:
            x=box['x']+8
            end=box['x']+box['width']-8
            if direction<0:x,end=end,x
            if os.getenv('JX_BROWSER')=='webkit':
                page.mouse.move(x,y)
                page.mouse.down()
                page.mouse.move(end,y,steps=8)
                page.mouse.up()
            else:
                for i in range(9):
                    cdp.send('Input.dispatchTouchEvent',dict(type='touchStart' if not i else 'touchMove',
                        touchPoints=[dict(x=x+(end-x)*i/8,y=y)]))
                cdp.send('Input.dispatchTouchEvent',dict(type='touchEnd',touchPoints=[]))
            expect(slider).to_have_value(slider.get_attribute('max' if direction>0 else 'min'))
            assert page.evaluate('key=>JSON.parse(localStorage.getItem("glass-"+key))',key)==slider.input_value()
    page.fill('#blur','16')
    page.fill('#alpha','56')
    assert old != preview.evaluate('(el)=>getComputedStyle(el).backgroundColor')
    for key,cls in [('motion','moving'),('transitions','flow'),('signals','animated'),
                    ('reflections','lit'),('frosted','frosted')]:
        page.uncheck('#'+key)
        assert not page.evaluate('cls=>document.documentElement.classList.contains(cls)',cls)
        assert page.evaluate('key=>localStorage.getItem("glass-"+key)',key)=='false'
    assert page.locator('#blur').is_disabled()
    page.click('#defaults')
    assert page.locator('#blur').is_enabled()
    assert page.locator('html.moving.flow.animated.frosted.lit').count()==1
    page.locator('#settings .scroll').evaluate('(el)=>el.scrollTop=el.scrollHeight')
    assert page.locator('#settings .scroll').evaluate('(el)=>el.scrollTop>0')
    page.click('#ping')
    page.locator('#results',has_text='نام محلی پاسخ داد').wait_for()
    page.click('#done')
    page.click('#smsApp')
    page.click('#new')
    page.get_by_text('Fixture',exact=True).click()
    page.fill('#draft','synthetic draft')
    def keyboard_size(height,offset):
        page.evaluate("""([h,y])=>{
            Object.defineProperties(visualViewport,{height:{value:h,configurable:true},
                offsetTop:{value:y,configurable:true}});
            visualViewport.dispatchEvent(new Event('resize'));
            visualViewport.dispatchEvent(new Event('scroll'));
        }""",[height,offset])
        page.wait_for_timeout(120)
    keyboard_size(330,125)
    page.tap('#simWrap')
    page.wait_for_timeout(480)
    assert not page.is_visible('#simPanel')
    assert page.evaluate("document.activeElement!==$('draft')")
    keyboard_size(510,0)
    assert not page.is_visible('#simPanel')
    page.evaluate("""()=>{
        delete visualViewport.height;
        delete visualViewport.offsetTop;
        visualViewport.dispatchEvent(new Event('resize'));
    }""")
    page.wait_for_selector('#simPanel',timeout=3000)
    page.wait_for_timeout(450)
    box=page.locator('#simPanel').bounding_box()
    assert box['y']+box['height']>=645
    page.locator('#simChoices button').nth(2).tap()
    page.wait_for_selector('#simPanel',state='hidden')
    assert page.input_value('#sim')=='102'
    assert page.input_value('#draft')=='synthetic draft'
    page.tap('#simWrap')
    page.click('#cancelSim')
    page.wait_for_selector('#simPanel',state='hidden')
    assert page.input_value('#sim')=='102'

    expect(page.locator('#guide')).to_contain_text('هزینه')
    assert page.input_value('#draft') == 'synthetic draft'
    assert page.evaluate('document.documentElement.scrollWidth <= 375')
    page.locator('#updateStatus',has_text='آخرین').wait_for(state='attached')
    page.evaluate("document.getElementById('repair').click()")
    page.locator('#updateStatus',has_text='آماده').wait_for(state='attached')
    assert page.input_value('#draft') == 'synthetic draft'
    page.click('#send')
    page.locator('#feedback',has_text='سپرده').wait_for()
    assert page.input_value('#draft') == ''
    page.locator('#feedback').wait_for(state='hidden')
    page.click('#back')
    page.click('#new')
    page.click('#numbers')
    page.click('#sound')
    assert page.get_attribute('#sound','aria-pressed') == 'false'
    page.set_viewport_size({'width':667,'height':375})
    assert page.locator('#contacts').bounding_box()['height']>50
    page.click('#closePicker')
    page.set_viewport_size({'width':375,'height':667})
    revoked = True
    page.reload()
    page.wait_for_selector('#diagnostics')
    assert 'حذف' in page.text_content('#messages')
    page.click('#rescan')
    page.wait_for_selector('#scan')
    assert not page.is_visible('#linking')
    assert not errors, errors
    browser.close()
    server.shutdown()
    print('Hosted UI, gallery paging, zoom and export, settings, call events, pairing, signed reconnect after IP change, contacts, draft, repair and revocation passed')
