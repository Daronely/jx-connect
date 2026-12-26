"""Desktop pairing against synthetic LAN responses, without Windows or SMS."""
from base64 import b64decode
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import os
import shutil
from threading import Thread
from urllib.parse import urlsplit

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding
from playwright.sync_api import sync_playwright, expect


class Static(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


keys = []
proofs = []
local = 'jx-12345678-123.local'


def phone(url, body, auth):
    parsed = urlsplit(url)
    assert parsed.netloc == '192.168.1.9:43871'
    if parsed.path == '/pc-offer':
        assert not auth and not keys
        keys.append(b64decode(body['key']))
        return dict(name=local, status='pending')
    if parsed.path == '/pc-challenge':
        assert not auth
        return dict(challenge='JX-Connect/v1|' + parsed.netloc + '|' + chr(97+len(proofs))*43)
    if parsed.path == '/pc-resume':
        assert not auth
        serialization.load_der_public_key(keys[0]).verify(
            b64decode(body['signature']), body['challenge'].encode(), padding.PKCS1v15(), hashes.SHA256())
        proofs.append(True)
        return dict(key='k'*43)
    assert auth == 'Bearer ' + 'k'*43
    return [] if parsed.path == '/inbox' else dict(status='off')


with ThreadingHTTPServer(('127.0.0.1', 0), Static) as server, sync_playwright() as pw:
    Thread(target=server.serve_forever, daemon=True).start()
    browser = pw.chromium.launch(executable_path=shutil.which('chromium') if not os.getenv('GITHUB_ACTIONS') else None, args=['--no-sandbox'])
    page = browser.new_page(viewport={'width':1280, 'height':800})
    page.set_default_timeout(10000)
    page.expose_function('pcMock', phone)
    page.add_init_script("""
      const original = window.fetch;
      window.fetch = async (input,opt) => {
        if (!String(input).startsWith('https://')) return original(input,opt);
        const data=await pcMock(String(input),opt.body?JSON.parse(opt.body):null,opt.headers?.Authorization||'');
        return new Response(JSON.stringify(data),{headers:{'X-JX-Local':'jx-12345678-123.local','X-JX-Trusted':'yes'}});
      };
    """)
    page.goto(f'http://127.0.0.1:{server.server_port}/web/?desktop=1')
    page.fill('#pcIp','8.8.8.8')
    page.click('#pcRequest')
    assert not keys
    page.fill('#pcIp','192.168.1.9')
    page.click('#pcRequest')
    page.wait_for_selector('#pcFinish')
    expect(page.locator('#pcState')).to_contain_text(sha256(keys[0]).hexdigest()[:8])
    page.click('#pcFinish')
    page.wait_for_selector('#hub.ready')
    assert page.locator('#hub').bounding_box()['width']>750
    page.reload()
    page.wait_for_selector('#hub.ready')
    assert len(keys)==1 and len(proofs)==2
    # USB bootstrap supplies the address, never a credential. Android approval
    # is represented here by availability of its challenge endpoint.
    keys.clear()
    page.evaluate("pairing.forget()")
    page.add_init_script("window.__jxDesktop=true;window.__jxUSB='192.168.1.9';window.ipc={postMessage:()=>{}};")
    page.reload()
    page.wait_for_selector('#pcFinish')
    page.wait_for_selector('#hub.ready')
    assert len(keys)==1 and len(proofs)==3
    browser.close()
    server.shutdown()
    print('Desktop address validation, code, signature, layout and signed reopen passed')
