import json;from http.server import *
class H(BaseHTTPRequestHandler):
    def go(s):
        n=int(s.headers.get('content-length') or 0);b=s.rfile.read(n).decode();a=s.headers.get('authorization','');print(s.command,s.path,b[:300],a,flush=True);c=200
        if s.path.endswith('/join'):o={'device':{'id':'d1','secret':'s1'},'token':'t1'} if 'good' in b else None
        elif s.path.endswith('/unlock'):o={'token':'t2'}
        elif a not in('Bearer t1','Bearer t2'):o=None
        elif s.path.endswith('/skully'):o={'labels':{'midnight reps':['Gym']},'all':['Hype','Gym','Calm']}
        elif s.path.endswith('/chat'):
            q=json.loads(b);o={'reply':'Heavy one for you.','song':q['songs'][0]['id'],'play':False}
        else:o={'ok':True}
        if o is None:c=401;o={'error':'That link has expired. Tap Connect again.'}
        d=json.dumps(o).encode();s.send_response(c);s.send_header('content-type','application/json');s.send_header('content-length',str(len(d)));s.end_headers();s.wfile.write(d)
    do_GET=do_POST=go
    def log_message(s,*a):pass
ThreadingHTTPServer(('0.0.0.0',8080),H).serve_forever()
