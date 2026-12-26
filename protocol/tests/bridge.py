"""Two real local WebRTC peers. Only Android signaling and the screen source are synthetic."""
import os
import shutil
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from playwright.sync_api import sync_playwright, expect


class Quiet(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


state = {}


def signal(pc, body):
    if body['action'] == 'offer':
        assert pc
        state.update(id=body['id'], offer=body['sdp'])
    if body['action'] == 'answer':
        assert not pc and body['id'] == state['id']
        state['answer'] = body['sdp']
    if body['action'] == 'end':
        state.clear()
    if not state:
        return dict(status='idle')
    return dict(status='connected' if 'answer' in state else 'waiting',
                id=state['id'], sdp=state.get('answer' if pc else 'offer'))


with ThreadingHTTPServer(('127.0.0.1',0),Quiet) as server, sync_playwright() as pw:
    Thread(target=server.serve_forever, daemon=True).start()
    browser=pw.chromium.launch(executable_path=shutil.which('chromium') if not os.getenv('GITHUB_ACTIONS') else None,args=['--no-sandbox'])
    errors=[]
    pages=[]
    for pc in [True, False]:
        page=browser.new_page(viewport=dict(width=1180 if pc else 375,height=740 if pc else 667))
        page.on('pageerror',lambda err: errors.append(str(err)))
        pages.append(page)
        page.set_default_timeout(16000)
        page.expose_function('testSignal',signal)
        page.add_init_script("""
        const original=window.fetch;
        Object.defineProperty(navigator,'standalone',{value:true});
        window.fetch=async(input,options)=>{
          if(!String(input).startsWith('https://'))return original(input,options);
          const path=new URL(input).pathname;
          const data=path==='/screen-link'?await testSignal(document.documentElement.classList.contains('desktop'),JSON.parse(options.body)):
            path==='/inbox'?[]:path==='/ping'?{status:'pong'}:{status:'off'};
          return new Response(JSON.stringify(data),{headers:{'X-JX-Local':'jx-12345678-123.local','X-JX-Trusted':'yes'}});
        };
        navigator.mediaDevices.getDisplayMedia=async()=>{
          const canvas=document.createElement('canvas');
          canvas.width=320;canvas.height=240;
          const ctx=canvas.getContext('2d');
          setInterval(()=>{ctx.fillStyle='#2395ac';ctx.fillRect(0,0,320,240)},80);
          return canvas.captureStream(10);
        };
        """)
        url=f'http://127.0.0.1:{server.server_port}/web/'+('?desktop=1' if pc else '?laptop=1')
        # Load the optional peer mode before a QR hash clears the URL query.
        page.goto(url)
        page.evaluate("link=>location.hash=link",'https://192.168.1.9:43871/#'+'a'*43)
        page.wait_for_selector('#hub.ready')
        if pc:
            page.click('#laptopTab')
            page.click('#connectWin')
    desk,phone=pages
    phone.click('#laptopTab')
    phone.click('#connectWin')
    phone.wait_for_selector('#linkedWin')
    desk.fill('#peerText','<example>')
    desk.click('#peerForm button')
    expect(phone.locator('#peerLog p')).to_have_text('<example>')
    phone.fill('#peerText','reply')
    phone.click('#peerForm button')
    expect(desk.locator('#peerLog .theirs')).to_have_text('reply')
    desk.click('#castWin')
    expect(phone.locator('#desktopFeed')).to_have_js_property("videoWidth",320,timeout=14000)
    assert phone.evaluate("document.documentElement.scrollWidth<=375")
    desk.click('#castWin')
    phone.wait_for_selector('#desktopFeed',state='hidden')
    phone.click('#endWin')
    desk.wait_for_selector('#linkedWin',state='hidden')
    assert not errors,errors
    browser.close()
    server.shutdown()
    print('WebRTC connection, text both ways, live video, stop and disconnect passed')
