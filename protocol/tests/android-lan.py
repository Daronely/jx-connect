"""Probe the published app in a disposable Android emulator without logging QR contents."""
import json
import plistlib
import re
import ssl
import subprocess
import time
import xml.etree.ElementTree as ET
from urllib.parse import urlsplit

import zxingcpp
from PIL import Image
from io import BytesIO


def adb(*args, data=None):
    return subprocess.run(['adb', *args], input=data, capture_output=True, check=True, timeout=20).stdout


def tap(text):
    for attempt in range(4):
        for retry in range(4):
            adb('shell', 'rm -f /data/local/tmp/jx.xml')
            adb('shell', 'uiautomator dump /data/local/tmp/jx.xml')
            try:
                root = ET.fromstring(adb('exec-out', 'cat /data/local/tmp/jx.xml'))
                break
            except (ET.ParseError,subprocess.CalledProcessError):
                if retry == 3:
                    raise RuntimeError('Android UI hierarchy unavailable') from None
                time.sleep(1)
        for node in root.iter('node'):
            if text in node.get('text', ''):
                x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
                adb('shell', 'input', 'tap', str((x + right)//2), str((y + bottom)//2))
                return
        adb('shell', 'input swipe 400 950 400 400 300')
    raise RuntimeError('Android action missing: ' + text)


def qr():
    for _ in range(12):
        time.sleep(1)
        result = zxingcpp.read_barcode(Image.open(BytesIO(adb('exec-out', 'screencap', '-p'))))
        if result:
            return result.text
    raise RuntimeError('No pairing QR on Android screen')


def request(endpoint, path, method='GET', context=None, headers='', body=b''):
    host = endpoint.hostname
    data = f'{method} {path} HTTP/1.1\r\nHost: {endpoint.netloc}\r\nConnection: close\r\n{headers}\r\n'.encode() + body
    process = subprocess.Popen(['adb', 'shell', '-T', 'toybox', 'nc', host, str(endpoint.port)],
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    try:
        if context is None:
            process.stdin.write(data)
            process.stdin.flush()
            return process.stdout.read()
        incoming, outgoing = ssl.MemoryBIO(), ssl.MemoryBIO()
        tls = context.wrap_bio(incoming, outgoing, server_hostname=host)
        def run(action):
            while True:
                try:
                    value = action()
                except ssl.SSLWantReadError:
                    process.stdin.write(outgoing.read())
                    process.stdin.flush()
                    chunk = process.stdout.read1(65536)
                    if not chunk:
                        incoming.write_eof()
                    else:
                        incoming.write(chunk)
                else:
                    process.stdin.write(outgoing.read())
                    process.stdin.flush()
                    return value
        run(tls.do_handshake)
        run(lambda: tls.write(data))
        response = b''
        while True:
            try:
                part = run(tls.read)
            except ssl.SSLEOFError:
                break
            if not part:
                return response
            response += part
        return response
    finally:
        process.kill()
        process.wait()


adb('shell', 'wm size 1080x2400')
adb('shell', 'wm density 320')
adb('shell', 'pm grant org.jxconnect.inbox android.permission.READ_SMS')
adb('shell', 'pm grant org.jxconnect.inbox android.permission.POST_NOTIFICATIONS')
adb('shell', 'am start -W -n org.jxconnect.inbox/org.jxconnect.SmsInboxActivity')
tap('مودم')
bootstrap = urlsplit(qr())
assert bootstrap.path == '/check'
profile = request(bootstrap, '/jx.mobileconfig').split(b'\r\n\r\n',1)[1]
root = plistlib.loads(profile)['PayloadContent'][0]['PayloadContent']
print('Profile fetched and parsed', flush=True)
tap('نمایش QR صندوق')
endpoint = urlsplit(urlsplit(qr()).fragment)
assert endpoint.hostname == bootstrap.hostname and endpoint.scheme == 'https'
ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
ctx.load_verify_locations(cadata=root)
origin = 'Origin: https://jx3.ir\r\n'
preflight = request(endpoint, '/inbox', 'OPTIONS', ctx, origin+'Access-Control-Request-Method: GET\r\nAccess-Control-Request-Headers: authorization\r\n')
assert b' 204 ' in preflight and b'access-control-allow-origin: https://jx3.ir' in preflight.lower()
print('Trusted TLS and browser preflight passed', flush=True)
response = request(endpoint, '/inbox', 'GET', ctx, origin+'Authorization: Bearer '+endpoint.fragment+'\r\n')
assert b' 200 ' in response[:30], response[:20]
assert isinstance(json.loads(response.split(b'\r\n\r\n',1)[1]),list)
print('Authenticated inbox returned an array')
# A QR alone must not grant access to phone controls or notifications.
for route in ['/device','/notices']:
    assert b' 403 ' in request(endpoint,route,'GET',ctx,origin+'Authorization: Bearer '+endpoint.fragment+'\r\n')[:30]

# Use a synthetic browser identity. No carrier operations or real contacts.
from base64 import b64encode, b64decode
from hashlib import sha256
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa


def post(path, value, extra=''):
    body = json.dumps(value).encode()
    return request(endpoint, path, 'POST', ctx, origin+extra+f'Content-Type: text/plain\r\nContent-Length: {len(body)}\r\n', body)


def payload(response):
    assert b' 200 ' in response[:30]
    return json.loads(response.split(b'\r\n\r\n',1)[1])


assert payload(request(endpoint,'/ping','GET',ctx,origin))['status'] == 'pong'
assert b' 403 ' in request(endpoint,'/contacts','GET',ctx,origin+'Authorization: Bearer '+endpoint.fragment+'\r\n')[:30]
key = rsa.generate_private_key(public_exponent=65537,key_size=2048)
der = key.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
offer = {'key':b64encode(der).decode()}
assert b' 403 ' in post('/pair',offer)[:30]
assert payload(post('/pair',offer,'Authorization: Bearer '+endpoint.fragment+'\r\n'))['status'] == 'pending'
time.sleep(3)
tap(sha256(der).hexdigest()[:8])
tap('کد یکسان است')
time.sleep(1)
adb('shell','am force-stop org.jxconnect.inbox')
adb('shell','am start -W -n org.jxconnect.inbox/org.jxconnect.SmsInboxActivity')
tap('شروع با شبکه')
time.sleep(5)
assert b' 403 ' in request(endpoint,'/inbox','GET',ctx,origin+'Authorization: Bearer '+endpoint.fragment+'\r\n')[:30]
challenge = payload(request(endpoint,'/challenge','GET',ctx,origin))['challenge']
assert challenge.startswith('JX-Connect/v1|'+endpoint.netloc+'|')
proof = {'challenge':challenge,'signature':b64encode(key.sign(challenge.encode(),padding.PKCS1v15(),hashes.SHA256())).decode()}
fresh = payload(post('/resume',proof))['key']
assert fresh != endpoint.fragment
assert b' 403 ' in post('/resume',proof)[:30]
assert isinstance(payload(request(endpoint,'/inbox','GET',ctx,origin+'Authorization: Bearer '+fresh+'\r\n')),list)
auth = origin+'Authorization: Bearer '+fresh+'\r\n'
assert b' 403 ' in request(endpoint,'/gallery','GET',ctx,origin)[:30]
assert b' 403 ' in request(endpoint,'/gallery','GET',ctx,'Authorization: Bearer '+fresh+'\r\n')[:30]
assert b' 403 ' in request(endpoint,'/call','GET',ctx,origin)[:30]
assert payload(request(endpoint,'/call','GET',ctx,auth))['status']=='off'
assert payload(request(endpoint,'/gallery','GET',ctx,auth)) == []
for route in ['/device','/audio','/notices','/history']:
    assert b' 403 ' in request(endpoint,route,'GET',ctx,origin)[:30]
    result=payload(request(endpoint,route,'GET',ctx,auth))
    assert result['status']==('ok' if route=='/device' else 'off')
assert b' 403 ' in post('/tools',{'op':'list'})[:30]
assert b' 403 ' in request(endpoint,'/shared-file?id=unknown','GET',ctx,auth)[:30]
extra='Authorization: Bearer '+fresh+'\r\n'
tools=payload(post('/tools',{'op':'list'},extra))
assert tools['status']=='ok' and not any(tools[k] for k in ('files','notes','screen','controls','dial','flash'))
assert tools['tree']==''
assert payload(post('/tools',{'op':'directory'},extra))['status']=='off'
assert payload(post('/tools',{'op':'editContact','key':'invalid'},extra))['status']=='off'
assert payload(post('/tools',{'op':'deleteContact','key':'invalid'},extra))['status']=='off'
assert payload(post('/tools',{'op':'fileTrash','tree':'','id':'invalid'},extra))['status']=='blocked'
assert payload(post('/tools',{'op':'touch','ticket':'invalid'},extra))['status']=='blocked'
assert b' 403 ' in request(endpoint,'/portrait?id=unknown','GET',ctx,auth)[:30]
assert payload(post('/tools',{'op':'callControl','action':'answer','token':'invalid'},extra))['status']=='off'
assert payload(post('/tools',{'op':'trash','id':'invalid'},extra))['status']=='off'
assert payload(post('/tools',{'op':'lines'},extra))['lines']==[]
assert payload(post('/tools',{'op':'browse','tree':'unknown'},extra))['status']=='expired'
for op in ('prepare','dial','write','frame','wifi','bluetooth','torch'):
    assert payload(post('/tools',{'op':op},extra))['status']=='off'
print('Companion controls default off and unknown file rejected')
assert payload(post('/audio',{'command':'find'},'Authorization: Bearer '+fresh+'\r\n'))['status']=='off'
assert b' 403 ' in request(endpoint,'/media?id=unknown','GET',ctx,auth)[:30]
# PC credentials are independent, and must not evict an approved iPhone.
pc = rsa.generate_private_key(public_exponent=65537,key_size=2048)
spki = pc.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
pc_offer = {'key':b64encode(spki).decode()}
assert b' 403 ' in post('/pc-offer',pc_offer)[:30]
def usb_info():
    return adb('shell','content query --uri content://org.jxconnect.inbox.usb/info')
assert b'ca=' not in usb_info()
tap('اتصال ویندوز')
usb=usb_info()
assert b'address='+endpoint.hostname.encode()+b', ca=' in usb
assert b64decode(usb.split(b'ca=')[1].strip())==root
print('USB public certificate available during invitation')
tap('بستن')
assert payload(post('/pc-offer',pc_offer))['status']=='pending'
assert b' 403 ' in request(endpoint,'/pc-challenge','GET',ctx,origin)[:30]
time.sleep(3)
tap(sha256(spki).hexdigest()[:8])
tap('تأیید رایانه')
time.sleep(1)
nonce = payload(request(endpoint,'/pc-challenge','GET',ctx,origin))['challenge']
signed = {'challenge':nonce,'signature':b64encode(pc.sign(nonce.encode(),padding.PKCS1v15(),hashes.SHA256())).decode()}
pc_token = payload(post('/pc-resume',signed))['key']
assert pc_token!=fresh and b' 403 ' in post('/pc-resume',signed)[:30]
pc_headers=origin+'Authorization: Bearer '+pc_token+'\r\n'
assert isinstance(payload(request(endpoint,'/inbox','GET',ctx,pc_headers)),list)
pc_extra='Authorization: Bearer '+pc_token+'\r\n'
offer={'action':'offer','id':'f'*32,'sdp':'v=0 test'}
assert b' 403 ' in post('/screen-link',offer,extra)[:30]
assert payload(post('/screen-link',offer,pc_extra))['status']=='waiting'
assert payload(post('/screen-link',{'action':'poll'},extra))['sdp']==offer['sdp']
assert payload(post('/screen-link',dict(offer,action='answer'),extra))['status']=='connected'
assert payload(post('/screen-link',{'action':'poll','id':offer['id']},pc_extra))['sdp']==offer['sdp']
tap('قطع دسترسی رایانه')
time.sleep(1)
assert b' 403 ' in request(endpoint,'/inbox','GET',ctx,pc_headers)[:30]
assert isinstance(payload(request(endpoint,'/inbox','GET',ctx,auth)),list)
print('Desktop enrollment, replay protection, independent access and revocation passed')
print('Ping, contact denial, persistent pairing, expired session and replay rejection passed')

adb('shell','input keyevent KEYCODE_HOME')
adb('shell','input keyevent KEYCODE_SLEEP')
try:
    time.sleep(12)
    assert b'SharingService' in adb('shell','dumpsys activity services org.jxconnect.inbox')
    assert isinstance(payload(request(endpoint,'/inbox','GET',ctx,origin+'Authorization: Bearer '+fresh+'\r\n')),list)
    print('Authenticated local service responded while screen was off')
finally:
    adb('shell','input keyevent KEYCODE_WAKEUP')
