"""Private music catalogue and byte-range streaming for Echo Muse."""
import ipaddress, hashlib, hmac, io, json, mimetypes, os, re, socket, ssl, sys, time
import threading, shutil, subprocess
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
LAN = ipaddress.ip_network(os.environ['MUSIC_LAN'])
if not LAN.is_private: raise ValueError('Private subnet required')
try:
    import mutagen
except ImportError:
    mutagen = None

ROOT = (Path.home() / 'Music').resolve(strict=True)
HERE = Path(__file__).resolve().parent
HOST, PORT = '0.0.0.0', 18443
KEY = (HERE / 'access').read_text().strip()
if len(KEY) < 40: raise ValueError('Music access key missing or too short')
FORMATS = {'.mp3','.flac','.m4a','.ogg','.aac','.opus','.wav','.wma'}
FF = shutil.which('ffmpeg')
CACHE = HERE / 'cache'
CACHE.mkdir(exist_ok=True)

def metadata(p):
    artist = p.relative_to(ROOT).parts[0] if p.parent != ROOT else ''
    album = p.parent.name if len(p.relative_to(ROOT).parts)>2 else ''
    title, duration = p.stem, 0
    if mutagen:
        try:
            m = mutagen.File(p, easy=True)
            def tag(k, default):
                return str(m.get(k,[default])[0]).strip() or default
            title,artist,album = tag('title',title),tag('artist',artist),tag('album',album)
            duration = round(m.info.length)
        except Exception:
            pass
    return [title[:240],artist[:160],album[:160],duration]

def scan():
    docs, files = [], {}
    for folder, dirs, names in os.walk(ROOT,followlinks=False):
        dirs[:] = sorted(d for d in dirs if not d.startswith('.') and not (Path(folder)/d).is_symlink())
        for name in sorted(names):
            p = Path(folder)/name
            ext = p.suffix.lower()
            if name.startswith('.') or ext not in FORMATS or (ext=='.wma' and not FF): continue
            try:
                if p.is_symlink() or not p.is_file() or not p.resolve().is_relative_to(ROOT): continue
                st=p.stat()
                if not st.st_size: continue
                rel=str(p.relative_to(ROOT))
                key=hashlib.sha256(os.fsencode(rel)).hexdigest()[:24]
                files[key]=p
                docs.append([key,*metadata(p),str(p.parent.relative_to(ROOT)),ext[1:]])
            except OSError:
                continue
    return files,json.dumps(docs,ensure_ascii=True,separators=(',',':')).encode()

def picture(p):
    if not FF: return None
    candidates = [p]
    for a in p.parent.iterdir():
        if a.suffix.lower() in ('.jpg','.jpeg','.png') and not a.is_symlink() and a.is_file():
            candidates.append(a)
    for a in candidates[:3]:
        result=subprocess.run([FF,'-nostdin','-v','error','-protocol_whitelist','file','-i',str(a),
            '-map','0:v:0','-frames:v','1','-vf','scale=480:480:force_original_aspect_ratio=decrease',
            '-f','image2pipe','-vcodec','mjpeg','pipe:1'],stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,timeout=10)
        if result.returncode==0 and result.stdout: return result.stdout
    return None

convert_lock=threading.Lock()
def audio(key,p):
    if p.suffix.lower()!='.wma': return p
    dest=CACHE/(key+'.mp3')
    with convert_lock:
        if not dest.exists() or dest.stat().st_mtime < p.stat().st_mtime:
            tmp=dest.with_suffix('.tmp')
            try:
                subprocess.run([FF,'-y','-nostdin','-v','error','-protocol_whitelist','file','-i',str(p),'-vn','-b:a','192k','-f','mp3',str(tmp)],
                    stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,timeout=90,check=True)
                tmp.replace(dest)
            finally: tmp.unlink(missing_ok=True)
            for old in sorted(CACHE.glob('*.mp3'),key=lambda f:f.stat().st_mtime)[:-10]:
                if old!=dest: old.unlink(missing_ok=True)
    return dest

def limits(spec,n):
    if not spec: return 0,n-1
    m=re.fullmatch(r'bytes=(\d+)-(\d*)',spec)
    if not m: raise ValueError
    start=int(m[1]); end=min(n-1,int(m[2])) if m[2] else n-1
    if start>end: raise ValueError
    return start,end

class Handler(BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(self,*args): pass
    def do_HEAD(self): self.do_GET()
    def do_GET(self):
        try:
            if not hmac.compare_digest(self.headers.get('Authorization','').encode(),('Bearer '+KEY).encode()):
                return self.send_error(401)
            files,doc=INDEX
            if self.path=='/library':
                return self.stream(io.BytesIO(doc),len(doc),'application/json')
            m=re.fullmatch(r'/(audio|art)/([a-f0-9]{24})',self.path)
            if not m or m[2] not in files: return self.send_error(404)
            p=files[m[2]]
            if p.is_symlink() or p.resolve()!=p or not p.is_file(): return self.send_error(404)
            if m[1]=='art':
                data=picture(p)
                if not data: return self.send_error(404)
                return self.stream(io.BytesIO(data),len(data),'image/jpeg')
            p=audio(m[2],p)
            with p.open('rb') as f:
                self.stream(f,os.fstat(f.fileno()).st_size,mimetypes.guess_type(p)[0] or 'application/octet-stream')
        except (ConnectionError,TimeoutError): self.close_connection=True
        except (OSError,subprocess.SubprocessError): self.send_error(503)
    def stream(self,f,n,mime):
        spec=self.headers.get('Range')
        try: start,end=limits(spec,n)
        except ValueError: return self.send_error(416)
        self.send_response(206 if spec else 200)
        self.send_header('Content-Type',mime)
        self.send_header('Accept-Ranges','bytes')
        self.send_header('Cache-Control','private, no-store')
        if spec: self.send_header('Content-Range',f'bytes {start}-{end}/{n}')
        left=end-start+1
        self.send_header('Content-Length',str(left))
        self.end_headers()
        if self.command=='HEAD': return
        f.seek(start)
        while left:
            buf=f.read(min(left,65536))
            if not buf: self.close_connection=True; return
            self.wfile.write(buf)
            left-=len(buf)

class Server(ThreadingHTTPServer):
    def verify_request(self,request,client_address):
        return ipaddress.ip_address(client_address[0]) in LAN
    def process_request_thread(self,request,addr):
        request.settimeout(20)
        try:
            with ctx.wrap_socket(request,server_side=True) as tls:
                self.finish_request(tls,addr)
        except (ssl.SSLError,ConnectionError,TimeoutError): pass
        finally: self.shutdown_request(request)

def refresh():
    global INDEX
    while True:
        time.sleep(900)
        INDEX=scan()

if __name__=='__main__':
    INDEX=scan()
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.load_cert_chain(HERE/'server.crt',HERE/'server.key')
    threading.Thread(target=refresh,daemon=True).start()
    Server((HOST,PORT),Handler).serve_forever()
