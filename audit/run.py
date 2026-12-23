"""Throwaway audit driver: walks the UI with the D-pad and measures the blocker over CDP."""
import base64, json, re, subprocess, sys, time, traceback, urllib.request
from pathlib import Path
sys.path.insert(0, 'scripts')
from ui_control_contract import RemoteUi, adb, key
import websocket
PKG='com.reiniertutoriales.vireobrowsertv'; OUT=Path('audit-out'); OUT.mkdir(exist_ok=True)
PREFS=f'/data/data/{PKG}/shared_prefs'
def sh(*a, check=False): return adb('shell', *a, check=check)
def log(k, v): print('@@'+k+' '+json.dumps(v, ensure_ascii=False), flush=True)
def shot(name):
    raw=subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True,timeout=40).stdout
    (OUT/f'{name}.png').write_bytes(raw)
    j=subprocess.run(['convert','png:-','-resize','960x','-quality','62','jpg:-'],input=raw,capture_output=True).stdout
    print(f'@@IMG {name} '+base64.b64encode(j).decode(), flush=True)
def foc(root):
    return [(n.get('resource-id') or n.get('class'), n.get('text') or n.get('content-desc'), n.get('bounds')) for n in root.iter('node') if n.get('focused')=='true' and n.get('package')==PKG]
def pid(): return (sh('pidof',PKG).split() or [None])[0]
def pss():
    r={}
    for l in sh('dumpsys','meminfo').split('Total PSS by OOM')[0].splitlines():
        m=re.match(r'\s*([\d,]+)K: (\S*(?:vireobrowser|webview|sandboxed)\S*) \(pid (\d+)',l)
        if m: r[m[2][-60:]+'#'+m[3]]=int(m[1].replace(',',''))
    return r
def gfx(name):
    t=sh('dumpsys','gfxinfo',PKG); d={}
    for k in ('Total frames rendered','Janky frames','50th percentile','90th percentile','95th percentile','99th percentile','Number Slow UI thread'):
        m=re.search(re.escape(k)+r': ([^\n]+)',t); d[k]=m[1].strip() if m else None
    log('GFX',{name:d}); sh('dumpsys','gfxinfo',PKG,'reset')
def step(name, fn):
    try: fn(); log('STEP',{name:'ok'})
    except Exception as e: log('STEP',{name:'FAIL '+repr(e)[:400]}); traceback.print_exc(); shot('fail-'+name)
def start(url=None):
    a=['am','start','-W','-n',f'{PKG}/.activity.main.MainActivity']
    if url: a+=['-a','android.intent.action.VIEW','-d',"'"+url+"'"]
    return sh(*a)

def ui_audit():
    ui=RemoteUi(OUT,PKG,'ui')
    times=[]
    for i in range(5):
        sh('am','force-stop',PKG); time.sleep(2)
        m=re.search(r'TotalTime: (\d+)',start()); times.append(int(m[1]) if m else None); time.sleep(4)
    log('COLDSTART_MS',times); log('PSS_HOME',pss())
    time.sleep(8); sh('dumpsys','gfxinfo',PKG,'reset')
    snap=lambda n,s=True:(lambda r:(log('FOCUS',{n:foc(r)}),shot(n) if s else None,r)[-1])(ui.snapshot(n))
    key('DPAD_UP'); key('DPAD_DOWN'); r=snap('home')
    def capsule():
        r=ui.snapshot('c0'); ui.open_home_capsule(r); r=snap('capsule')
        for i in range(6): key('DPAD_RIGHT'); r=snap(f'capsule-r{i}', i==2)
        key('DPAD_DOWN'); r=snap('tabs-down')
        for i in range(3): key('DPAD_RIGHT'); snap(f'tabs-r{i}', False)
        gfx('capsule')
    step('capsule',capsule)
    def tomenu():
        r=ui.snapshot('m0')
        if not ui.has(r,'menu_button'): r=ui.open_home_capsule(r)
        for _ in range(3):
            if any('tab' in str(f[0]) for f in foc(r)): key('DPAD_UP'); r=ui.snapshot('m1')
        for d in ('RIGHT',)*7:
            if ui.focused(r,'menu_button'): break
            key('DPAD_'+d); r=ui.snapshot('m2')
        key('DPAD_CENTER'); time.sleep(1); return ui.snapshot('menu')
    def menu(entry):
        r=tomenu(); ui.move_to(r,'menu_'+entry,'DOWN',7); key('DPAD_CENTER'); time.sleep(2)
    step('menu',lambda:(tomenu(),snap('menu'),gfx('menu'),key('BACK')))
    def settings():
        menu('settings')
        for t in range(6):
            r=snap(f'settings-{t}')
            f=foc(r)
            for i in range(26):
                key('DPAD_DOWN')
                r=ui.snapshot('s'); n=foc(r); log('SET',{f'{t}.{i}':n})
                if i in (6,13,20): shot(f'settings-{t}-d{i}')
                if n==f: break
                f=n
            shot(f'settings-{t}-end'); gfx(f'settings-{t}')
            for i in range(30):
                key('DPAD_UP'); 
                if i%4==3 and any(str(x[0]).endswith('_tab') for x in foc(ui.snapshot('u'))): break
            before=foc(ui.snapshot('u')); key('DPAD_RIGHT'); 
            if foc(ui.snapshot('u'))==before: break
            key('DPAD_CENTER'); time.sleep(1)
        key('BACK'); time.sleep(1)
    step('settings',settings)
    def simple(e):
        menu(e); snap(e); key('DPAD_DOWN'); snap(e+'-d',False); key('BACK'); time.sleep(2); snap(e+'-back',False)
    for e in ('history','favorites','downloads'): step(e,lambda e=e:simple(e))
    def blocker():
        ui.open_home_capsule(ui.snapshot('b0')); r=ui.snapshot('b1')
        for _ in range(9):
            if ui.focused(r,'blocker_button'): break
            key('DPAD_UP' if any('tab' in str(f[0]) for f in foc(r)) else 'DPAD_LEFT' if ui.focused(r,'menu_button') else 'DPAD_RIGHT'); r=ui.snapshot('b2')
        assert ui.focused(r,'blocker_button')
        sh('input','keyevent','--longpress','KEYCODE_DPAD_CENTER'); time.sleep(1.5); snap('blocker-detail'); key('BACK')
        time.sleep(1); key('DPAD_CENTER'); time.sleep(1); snap('blocker-toggled'); key('DPAD_CENTER'); time.sleep(1)
    step('blocker',blocker)
    def address():
        r=ui.snapshot('a0'); r=ui.open_home_capsule(r)
        for _ in range(8):
            if ui.focused(r,'home_search'): break
            key('DPAD_LEFT'); r=ui.snapshot('a1')
        key('DPAD_CENTER'); time.sleep(2); snap('address-edit'); sh('input','text','wiki'); time.sleep(1); snap('address-suggest'); key('BACK'); key('BACK'); time.sleep(1); snap('address-back')
    step('address',address)
    def page():
        sh('am','force-stop',PKG); start('https://en.wikipedia.org/wiki/Television'); time.sleep(20); snap('page')
        sh('dumpsys','gfxinfo',PKG,'reset')
        for _ in range(12): sh('input','keyevent','--longpress','KEYCODE_DPAD_DOWN')
        snap('page-scroll'); gfx('page-pointer'); key('BACK'); time.sleep(1); snap('page-back-capsule'); key('BACK')
    step('page',page)
    def restored():
        sh('am','force-stop',PKG); start(); time.sleep(8); snap('home-stopped')
        key('HOME'); time.sleep(3); sh('am','force-stop',PKG); start(); time.sleep(10); snap('home-restored')
        start('https://example.com/'); time.sleep(6); key('HOME'); time.sleep(3)
        sh('am','force-stop',PKG); start(); time.sleep(12); snap('restored'); key('BACK'); time.sleep(1); snap('restored-capsule')
        for i in range(2): key('DPAD_DOWN'); snap(f'restored-down{i}')
    step('restored',restored)
    def content():
        key('BACK'); sh('am','force-stop',PKG); start('https://example.com/'); time.sleep(6); key('BACK'); time.sleep(1); snap('two-links')
        menu('settings'); key('DPAD_DOWN'); key('DPAD_RIGHT'); f=None
        for i in range(30):
            n=foc(ui.snapshot('g')); log('SET',{f'content.{i}':n})
            if n==f: break
            f=n; key('DPAD_DOWN')
            if i%5==4: shot(f'content-{i}')
        shot('content-end'); key('BACK')
    step('content',content)
    def visited():
        menu('history'); snap('history-filled'); key('BACK')
    step('visited',visited)
    log('CRASH',sh('logcat','-d','-b','crash')[-3000:])
    log('WARN',[l for l in sh('logcat','-d','--pid='+str(pid()),'*:W').splitlines()][-80:])

class Cdp:
    def __init__(s):
        p=pid(); subprocess.run(['adb','forward','tcp:9222',f'localabstract:webview_devtools_remote_{p}'],check=True)
        t=[x for x in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json',timeout=20)) if x['type']=='page']
        s.ws=websocket.create_connection(t[0]['webSocketDebuggerUrl'],suppress_origin=True,timeout=1); s.n=0; s.ev=[]
    def send(s,m,**p):
        s.n+=1; s.ws.send(json.dumps({'id':s.n,'method':m,'params':p})); i=s.n; end=time.time()+25
        while time.time()<end:
            try: d=json.loads(s.ws.recv())
            except websocket.WebSocketTimeoutException: continue
            if d.get('id')==i: return d.get('result',d)
            s.ev.append(d)
        return {}
    def drain(s,sec):
        end=time.time()+sec
        while time.time()<end:
            try: s.ev.append(json.loads(s.ws.recv()))
            except websocket.WebSocketTimeoutException: pass
def setpref(on):
    sh('am','force-stop',PKG); time.sleep(1)
    f=[x for x in sh('ls',PREFS).split() if 'short' not in x]
    for x in f:
        t=sh('cat',f'{PREFS}/{x}')
        if 'minimal_home_search_migrated' not in t: continue
        for k,v in (('adblock_enabled',on),('web_engine_debug',True)):
            t=re.sub(rf'\s*<boolean name="{k}"[^>]*/>','',t).replace('</map>',f'<boolean name="{k}" value="{str(v).lower()}" />\n</map>')
        subprocess.run(['adb','shell','-T',f"cat > '{PREFS}/{x}'"],input=t,text=True,check=True); return
    raise RuntimeError('prefs not found '+repr(f))
SITES=['https://en.wikipedia.org/wiki/Television','https://www.marca.com/','https://www.elmundo.es/','https://edition.cnn.com/','https://www.dailymail.co.uk/home/index.html','https://www.accuweather.com/','https://www.forbes.com/','https://www.sport.es/es/','https://www.clarin.com/']
TESTS=['https://adblock-tester.com/','https://adblock.turtlecute.org/','https://canyoublockit.com/extreme-test/','https://m.youtube.com/watch?v=aqz-KE-bpKQ']
def visit(url,on,tag,wait=22):
    start('https://vireobrowsertv.invalid/appcontent/home/' if False else 'https://example.com/'); time.sleep(8)
    c=Cdp(); 
    for m in ('Network.enable','Page.enable','Performance.enable'): c.send(m)
    c.send('Network.setCacheDisabled',cacheDisabled=True); c.ev=[]; t0=time.time()
    c.send('Page.navigate',url=url); c.drain(wait)
    req=set();fail={};size=0;status={};types={};hosts=set();load=None
    for e in c.ev:
        p=e.get('params',{});m=e.get('method')
        if m=='Network.requestWillBeSent': req.add(p['requestId']); hosts.add(re.sub(r'^\w+://([^/]*).*',r'\1',p['request']['url'])[:80])
        elif m=='Network.loadingFinished': size+=p.get('encodedDataLength',0)
        elif m=='Network.loadingFailed': fail[p.get('errorText')]=fail.get(p.get('errorText'),0)+1
        elif m=='Network.responseReceived': s=str(p['response']['status']); status[s]=status.get(s,0)+1
    met={x['name']:x['value'] for x in c.send('Performance.getMetrics').get('metrics',[])}
    ev=lambda x:(c.send('Runtime.evaluate',expression=x,returnByValue=True).get('result') or {}).get('value')
    nav=ev("(()=>{const n=performance.getEntriesByType('navigation')[0];const f=performance.getEntriesByName('first-contentful-paint')[0];return n&&{fcp:f&&Math.round(f.startTime),dcl:Math.round(n.domContentLoadedEventEnd),load:Math.round(n.loadEventEnd),frames:document.querySelectorAll('iframe').length}})()")
    log('VISIT',dict(url=url,on=on,tag=tag,req=len(req),hosts=len(hosts),kb=round(size/1024),fail=fail,status=status,nav=nav,
        task=round(met.get('TaskDuration',0),2),script=round(met.get('ScriptDuration',0),2),layout=round(met.get('LayoutDuration',0)+met.get('RecalcStyleDuration',0),2),heapmb=round(met.get('JSHeapUsedSize',0)/1e6,1),nodes=met.get('Nodes'),pss=pss()))
    if tag=='test': log('TEXT',{url:(ev('document.body.innerText') or '')[:3500]})
    shot(('on-' if on else 'off-')+re.sub(r'\W+','_',url)[8:40]+tag) if tag in('test','0') else None
    c.ws.close()
def blocker_audit():
    start(); time.sleep(5)
    for rep in range(1):
        for on in (True,):
            setpref(on); start(); time.sleep(12)
            for u in SITES[:3]: step(f'visit {on} {rep} {u}',lambda:visit(u,on,str(rep)))
            if rep==0:
                for u in TESTS: step(f'test {on} {u}',lambda:visit(u,on,'test',35))
            sh('am','force-stop',PKG)
    log('LOG',[l for l in sh('logcat','-d').splitlines() if 'AdBlocker' in l or 'vireo' in l.lower() and ('W ' in l or 'E ' in l)][-60:])
    sh('logcat','-c')

L='http://localhost:8000'
ADS=['https://www.popads.net/x','https://onclickads.net/x','https://popcash.net/x','https://main.exoclick.com/x','https://ad.doubleclick.net/x']
CASES=[('anuncio directo '+u.split('/')[2],'open',u) for u in ADS]+[('anuncio tras about:blank','delayed',ADS[0]),('anuncio por enlace _blank','blank_link',ADS[1]),
 ('anuncio tras redireccion','redirect',ADS[2]),('anuncio sin pulsar','auto',ADS[0]),('pagina original cambiada a anuncio','tabunder',ADS[0]),('pagina original cambiada a anuncio 2','tabunder',ADS[1]),('pagina original cambiada a anuncio 3','tabunder',ADS[2]),('pagina original a sitio normal','tabunder','https://example.com/'),('doble ventana','double',ADS[1]),
 ('legitima directa','open','https://example.com/'),('legitima _blank','blank_link','https://example.com/'),('legitima tras about:blank','delayed','https://example.com/'),
 ('legitima escrita con document.write','write','x'),('legitima que tarda 5 s','slow','https://example.com/'),('anuncio que tarda 5 s','slow',ADS[0]),('ventana vacia','blank','x'),('anuncio dentro de un marco','adframe',ADS[0]),('legitima sin pulsar','auto','https://example.com/')]
def targets(): return [x['url'] for x in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json',timeout=20)) if x['type']=='page']
def ev(c,x): return (c.send('Runtime.evaluate',expression=x,returnByValue=True).get('result') or {}).get('value')
def blocked_lines(): return [l.split(': ',1)[-1][:120] for l in sh('logcat','-d').splitlines() if re.search(r'Blocked (a|tab)',l)]
def click(c,expr,n=4):
    for i in range(n):
        key('DPAD_CENTER'); time.sleep(1.2)
        try:
            if ev(c,expr): return i+1
        except Exception: return i+1
    return 0
def popup(name,kind,u,on):
    from urllib.parse import quote
    sh('am','force-stop',PKG); sh('logcat','-c'); start(f'{L}/popup.html?c={kind}&u={quote(u,safe="")}'); time.sleep(6)
    c=Cdp(); n=0 if kind=='auto' else click(c,'window.clicked>0'); time.sleep(11 if kind in ('slow','blank','adframe') else 5)
    try: ret=ev(c,'window.ret')
    except Exception: ret='cerrada'
    log('POPUP',dict(case=name,on=on,presses=n,ret=ret,targets=[t[:90] for t in targets()],log=blocked_lines()))
    shot(('on-' if on else 'off-')+'popup-'+re.sub(r'\W+','_',name)); c.ws.close()
WALLS=['https://www.detectadblock.com/','https://www.bild.de/','https://www.spiegel.de/','https://www.clarin.com/','https://www.forbes.com/','https://www.macrumors.com/']
WORDS=r"""(()=>{const re=/ad.?block|adblocker|bloqueador|werbeblocker|bloqueur|turn off.{0,20}ad|disable.{0,25}ad|desactiva.{0,30}(anuncio|publicidad)/i;const out=[];
const w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);let n;while((n=w.nextNode())&&out.length<6){const t=n.data.trim();if(!t||!re.test(t))continue;const p=n.parentElement;if(!p||/SCRIPT|STYLE|NOSCRIPT/.test(p.tagName))continue;const r=p.getBoundingClientRect();if(r.width&&r.height&&p.checkVisibility())out.push([Math.round(r.top),t.slice(0,160)])}
return {scroll:getComputedStyle(document.body).overflow,chars:document.body.innerText.length,title:document.title.slice(0,80),hits:out}})()"""
NAIVE=['*googlesyndication.com*','*doubleclick.net*','*imasdk.googleapis.com*','*amazon-adsystem.com*','*google-analytics.com*','*googletagservices.com*','*adsbygoogle*','*/ads.js*','*pagead*','*prebid*','*adnxs*','*taboola*','*outbrain*','*criteo*']
HIDE="addEventListener('DOMContentLoaded',()=>{const s=document.createElement('style');s.textContent='.adsbox,.ad-placement,.pub_300x250,.textAd,.text-ad,.banner_ad,.adsbygoogle,.ads,.ad{display:none!important}';document.documentElement.append(s)})"
def naive(c): # positive control: a blocker with no anti-detection
    c.send('Network.enable'); c.send('Network.setCacheDisabled',cacheDisabled=True); c.send('Network.setBlockedURLs',urls=NAIVE); c.send('Page.addScriptToEvaluateOnNewDocument',source=HIDE)
def frames(c):
    out=[]
    def walk(t):
        f=t['frame']; w=c.send('Page.createIsolatedWorld',frameId=f['id']).get('executionContextId')
        if w:
            v=(c.send('Runtime.evaluate',expression=WORDS,contextId=w,returnByValue=True).get('result') or {}).get('value')
            if v and v['hits']: out.append([f['url'][:80],v['hits']])
        for k in t.get('childFrames',[])[:25]: walk(k)
    walk(c.send('Page.getFrameTree')['frameTree']); return out
def wall(u,on):
    mode={True:'on',False:'off',None:'naive'}[on]
    sh('am','force-stop',PKG); start('https://example.com/'); time.sleep(5); c=Cdp(); c.send('Page.enable'); c.send('Network.enable')
    if on is None: naive(c)
    c.ev=[]; c.send('Page.navigate',url=u); c.drain(16)
    log('WALL',dict(url=u,mode=mode,r=ev(c,WORDS),frames=frames(c))); shot(mode+'-wall-'+re.sub(r'\W+','_',u)[8:30])
    if 'detectadblock' in u:
        bad=[(e['params']['response']['url'][:160],e['params']['response']['status'],e['params']['response']['mimeType']) for e in c.ev if e.get('method')=='Network.responseReceived' and (e['params']['response']['status']>=400 or re.search('ad|pub',e['params']['response']['url'].split('detectadblock.com')[-1]))]
        log('DETAIL',dict(mode=mode,resp=bad,failed=[e['params'] for e in c.ev if e.get('method')=='Network.loadingFailed'][:10],
            urls=[e['params']['request']['url'][:160] for e in c.ev if e.get('method')=='Network.requestWillBeSent'],
            inline=ev(c,"[...document.scripts].filter(s=>!s.src&&/block|bait|ads/i.test(s.text)).map(s=>s.text.slice(0,3000)).slice(0,4)"),
            text=ev(c,"document.body.innerText.slice(0,5000)")))
    c.ws.close()
def detect(on):
    mode={True:'on',False:'off',None:'naive'}[on]
    sh('am','force-stop',PKG); start('https://example.com/'); time.sleep(5); c=Cdp(); c.send('Page.enable')
    if on is None: naive(c)
    c.send('Page.navigate',url=L+'/detect.html'); time.sleep(11)
    log('DETECT',dict(mode=mode,r=ev(c,'window.R'))); shot(('on-' if on else 'off-')+'detect'); c.ws.close()
def real(on):
    sh('am','force-stop',PKG); sh('logcat','-c'); start('https://canyoublockit.com/extreme-test/'); time.sleep(14)
    for i in range(6):
        key('DPAD_CENTER'); time.sleep(4)
    Cdp().ws.close()
    log('REAL',dict(on=on,targets=[t[:110] for t in targets()],log=blocked_lines())); shot(('on-' if on else 'off-')+'real')
    sh('logcat','-c')
def home_restored():
    ui=RemoteUi(OUT,PKG,'ui'); sh('pm','clear',PKG); start(); time.sleep(12)
    for n in ('home-first','home-restored'):
        key('DPAD_LEFT'); time.sleep(1); r=ui.snapshot(n); log('FOCUS',{n:foc(r)}); shot(n); key('HOME'); time.sleep(3); sh('am','force-stop',PKG); start(); time.sleep(12)
def popup_audit():
    step('home restored',home_restored)
    subprocess.run(['adb','reverse','tcp:8000','tcp:8000'],check=True); start(); time.sleep(6)
    for on in (True,False):
        setpref(on); start(); time.sleep(12)
        step(f'detect {on}',lambda:detect(on)); step(f'real {on}',lambda:real(on))
        if on: step('detect on 2',lambda:detect(True))
        if not on: step('detect naive',lambda:detect(None))
        for n,k,u in CASES: step(f'popup {on} {n}',lambda:popup(n,k,u,on))
def wall_audit():
    start(); time.sleep(5)
    for on in (True,False,None):
        setpref(bool(on)); start(); time.sleep(12)
        for u in WALLS: step(f'wall {on} {u}',lambda:wall(u,on))
{'ui':ui_audit,'blocker':blocker_audit,'popups':popup_audit,'walls':wall_audit}[sys.argv[1]]()
