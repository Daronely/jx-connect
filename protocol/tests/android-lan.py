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
        adb('shell', 'uiautomator dump /data/local/tmp/jx.xml')
        root = ET.fromstring(adb('exec-out', 'cat /data/local/tmp/jx.xml'))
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


def request(endpoint, path, method='GET', context=None, headers=''):
    host = endpoint.hostname
    data = f'{method} {path} HTTP/1.1\r\nHost: {endpoint.netloc}\r\nConnection: close\r\n{headers}\r\n'.encode()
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
