"""Local pages for the pop-up and detector checks; /r redirects like an ad exchange."""
import os
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse
os.chdir('audit/www')
class H(SimpleHTTPRequestHandler):
    def do_GET(self):
        p=urlparse(self.path)
        if p.path=='/r':
            self.send_response(302); self.send_header('Location',parse_qs(p.query)['u'][0]); self.end_headers(); return
        super().do_GET()
    def log_message(self,*a): pass
ThreadingHTTPServer(('127.0.0.1',8000),H).serve_forever()
