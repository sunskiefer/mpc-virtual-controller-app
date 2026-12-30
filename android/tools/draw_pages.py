"""Draws the tablet app's three pages (approved layouts) and writes the control maps from the same numbers.
Run: python3 draw_pages.py 1 ; 2 ; 3   (1 pads, 2 screen + knobs, 3 screen + keys)"""
import sys, json
import os
HERE=os.path.dirname(os.path.abspath(__file__)); ROOT=os.path.dirname(os.path.dirname(HERE)); OUT=os.environ.get('OUT') or os.path.join(ROOT,"android","assets")
sys.path[:0]=[os.path.join(ROOT,"tools"),ROOT]
import numpy as np
from PIL import Image, ImageDraw
import gen_force_panel as G, force_layout as FL, force_caps as caps
G._FONT_PATH="/usr/share/fonts/opentype/inter/Inter-Bold.otf"
PAGE=int(sys.argv[1]); W,H=2560,1600; FS=1.9; DIM=G.DIM
class L: pass
L.DESIGN_W,L.DESIGN_H=W,H
L.SCREEN_RECT=(18,18,2524,1354); L.BEZEL=(10,10,2540,1370)
L.SLOPE=(10,1385,1806,68)
L.PADS=[];L.TRACK_TILES=[];L.SUBS=[];L.BUTTONS=[]
L.MASTER_VOL=(0,-900);L.MASTER_VOL_PX=10;L.MASTER_LABEL=(0,-900,"",1)
xt=[]; ctl=[]
CFG=("LAUNCH","NOTE","STEP-SEQ","ARP")
WHITE=(215,213,205)
SLIM=os.path.join(HERE,"TitilliumWeb-Bold.ttf")
from PIL import ImageFont
def slim(p): return ImageFont.truetype(SLIM,p)
def px(t,w,cap,F=None): return int(min(cap,w/(F or G.font)(200).getlength(t)*200))
def size_of(n,w,h):
    """The letter height of a key's group: what fits its longest word. -> px, font"""
    if n in ("LEFT","RIGHT","UP","DOWN","DATA-MINUS","DATA-PLUS"): return 56 if h>70 else 46,G.font
    if n in ("KNOBS","LAUNCH","SELECT","EDIT","COPY","DELETE","MUTE","SOLO"): return (px("LAUNCH",w-20,46),G.font) if w>150 else (px("LAUNCH",w-12,46,slim),slim)
    if n in ("NOTE","STEP-SEQ","ARP","TAP-TEMPO","ARM","CLIP-STOP"): return px("TAP TEMPO",w-24,52),G.font
    if n.startswith("SCENE") or n in ("MASTER","STOP-ALL"): return (px("STOP ALL",w-18,42),G.font) if w>180 else (px("STOP ALL",w-16,46,slim),slim)
    if n.startswith("TRACK-SELECT"): return 44,G.font
    return px("NAVIGATE",w-24,min(46,h*.62)),G.font
def B(n,t,x,y,w,h,sub=None,cen=False,size=15):
    p,F=size_of(n,w,h); f=F(p); b=dict(name=n,label=t,rect=(x,y,w,h),size=p/FS,centred=cen or not t,fs=FS); ctl.append((n,(x,y,w,h)))
    if n in CFG: sub="CONFIG"
    if t and not cen:
        ex=6 if w<150 else 12
        b.update(lx=ex,ly=h/2 if not sub and h<90 else 12+p*.42,lf=f,sub=sub)
        if sub=="CONFIG": q=F(px("CONFIG",w-2*ex,min(36,int(p*.8)),F)); b.update(sx=ex,sy=h-12-q.size*.36,sf=q)
        elif sub=="CLEAR" and h<70: b["ly"]=h/2; b["lf"]=G.font(px("ASSIGN A",w-98,40)); b.update(sx=w-8,sy=h-15,sf=G.font(22),sc=WHITE,sa="rm")
        elif sub=="CLEAR": b.update(ly=10+p*.38,sx=ex,sy=h-18,sf=G.font(28),sc=WHITE)
        elif sub: b.update(lx=15,ly=30 if h>95 else 27,sx=15,sy=h-(24 if h>95 else 20),sf=G.font(34 if h>95 else 31),sc=DIM)
    L.BUTTONS.append(b)
sel=("NONE","8 BARS","4 BARS","2 BARS","1 BAR","1/4","1/8","1/16"); asg=("QUANTIZE","LENGTH","DOUBLE","CLEAR AUTO","METRONOME","TC","OCT\u2212","OCT+")
if PAGE==1:
  g=12; bw=231; bh=86; nw=160; y1=24; y2=24+bh+g; two=2*bh+g; x=24
  def grp(r1,r2,x):
    for c,(p,q) in enumerate(zip(r1,r2)): B(p[0],p[1],x+c*(bw+g),y1,bw,bh,cen=len(p[1])==1); B(q[0],q[1],x+c*(bw+g),y2,bw,bh,q[2] if len(q)>2 else None)
    return x+len(r1)*(bw+g)+20
  same=lambda *n:[(k,k) for k in n]
  x=grp(same("PLAY","STOP","REC"),same("MATRIX","CLIP","MIXER"),x)
  x=grp(same("UNDO","LOAD","SAVE"),same("MENU","NAVIGATE","SHIFT"),x)
  B("LEFT","\u25c0",x,y1,nw,two,cen=True); B("UP","\u25b2",x+nw+g,y1,nw,bh,cen=True); B("DOWN","\u25bc",x+nw+g,y2,nw,bh,cen=True); B("RIGHT","\u25b6",x+2*(nw+g),y1,nw,two,cen=True)
  x+=3*(nw+g)+20
  x=grp([("DATA-MINUS","\u2212"),("DATA-PLUS","+")],[("ASSIGN-A","ASSIGN A","CLEAR"),("ASSIGN-B","ASSIGN B","CLEAR")],x)
  py0=232; PP=139; PH=127; TY=232+8*139+2; TP=116; TH=103; LW=372; HW=180; RX=2336; RW=200
  left=((("KNOBS","KNOBS"),("LAUNCH","LAUNCH")),(("NOTE","NOTE"),),(("STEP-SEQ","STEP SEQ"),),(("SELECT","SELECT"),("EDIT","EDIT")),(("COPY","COPY"),("DELETE","DELETE")),(("ARP","ARP"),),(("TAP-TEMPO","TAP TEMPO"),),(("MUTE","MUTE"),("SOLO","SOLO")))
  for r,it in enumerate(left):
    for c,(n,t) in enumerate(it): B(n,t,24+c*(HW+g),py0+r*PP,LW if len(it)==1 else HW,PH)
  B("ARM","REC ARM",24,TY,LW,TH); B("CLIP-STOP","CLIP STOP",24,TY+TP,LW,TH)
  for r in range(8): B("SCENE-LAUNCH-%d"%(r+1),"LAUNCH",RX,py0+r*PP,RW,PH)
  B("MASTER","MASTER",RX,TY,RW,66); B("STOP-ALL","STOP ALL",RX,TY+76,RW,66)
  for c in range(8):
    x=408+c*241; FL.LEGEND["TRACK-SELECT-%d"%(c+1)]=(215,213,205)
    B("TRACK-SELECT-%d"%(c+1),str(c+1),x,TY,229,TH,sel[c]); 
    B("TRACK-ASSIGN-%d"%(c+1),"",x,TY+TP,229,TH); xt.append((x+114,TY+TP+TH/2,asg[c],G.font(px("METRONOME",205 if PAGE==1 else 228,40)),"mm"))
KEY=(2336,1498,200,67) if PAGE==1 else (2386,1512,156,76)
if PAGE==3:
  L.SCREEN_RECT=(290,160,2082,1216); L.BEZEL=(282,152,2098,1232)
  def R(n,t,x,y,w,h,**k): B(n,t,x,y,w,h,**k)
  h=62; ya,yb=18,88; sz=14
  for i,(p,q) in enumerate((("PLAY","MATRIX"),("STOP","CLIP"),("REC","MIXER"))): R(p,p,18+i*244,ya,234,h,size=sz); R(q,q,18+i*244,yb,234,h,size=sz)
  for i,(p,q) in enumerate((("UNDO","MENU"),("LOAD","NAVIGATE"),("SAVE","SHIFT"))): R(p,p,770+i*244,ya,234,h,size=sz); R(q,q,770+i*244,yb,234,h,size=sz)
  R("LEFT","\u25c0",1518,ya,162,132,cen=True); R("UP","\u25b2",1690,ya,162,h,cen=True); R("DOWN","\u25bc",1690,yb,162,h,cen=True); R("RIGHT","\u25b6",1862,ya,162,132,cen=True)
  R("DATA-MINUS","\u2212",2054,ya,239,h,cen=True); R("DATA-PLUS","+",2303,ya,239,h,cen=True)
  for i,(n,t) in enumerate((("ASSIGN-A","ASSIGN A"),("ASSIGN-B","ASSIGN B"))):
    x=2054+i*249; R(n,t,x,yb,239,h,sub="CLEAR")
  left=((("KNOBS","KNOBS"),("LAUNCH","LAUNCH","CONFIG")),(("NOTE","NOTE","CONFIG"),),(("STEP-SEQ","STEP SEQ","CONFIG"),),(("SELECT","SELECT"),("EDIT","EDIT")),(("COPY","COPY"),("DELETE","DELETE")),(("ARP","ARP","CONFIG"),),(("TAP-TEMPO","TAP TEMPO"),),(("MUTE","MUTE"),("SOLO","SOLO")))
  for r,it in enumerate(left):
    for c,b in enumerate(it): R(b[0],b[1],18+c*131,162+r*146,256 if len(it)==1 else 125,136,size=13.2)
  R("ARM","REC ARM",18,1330,256,120,size=sz); R("CLIP-STOP","CLIP STOP",18,1462,256,120,size=sz)
  for r in range(8): R("SCENE-LAUNCH-%d"%(r+1),"LAUNCH",2386,162+r*146,156,136,size=sz)
  R("MASTER","MASTER",2386,1330,156,82,size=sz); R("STOP-ALL","STOP ALL",2386,1421,156,82,size=sz)
  for c in range(8):
    x=286+c*261.5; w=252; FL.LEGEND["TRACK-SELECT-%d"%(c+1)]=(215,213,205)
    R("TRACK-SELECT-%d"%(c+1),str(c+1),x,1392,w,92,sub=sel[c]); R("TRACK-ASSIGN-%d"%(c+1),"",x,1494,w,92); xt.append((x+w/2,1540,asg[c],G.font(px("METRONOME",205 if PAGE==1 else 228,40)),"mm"))
L.BUTTONS.append(dict(name="VIEW",label="",rect=KEY,size=15,centred=True,fs=FS))
if PAGE!=3: xt.append((KEY[0]+KEY[2]/2,KEY[1]+KEY[3]/2,"KEYS",G.font(40),"mm"))
# pads
px,py,pw,ph,ppx,ppy=408,232,229,127,241,139
cols=dict(r=(255,70,50),o=(255,150,45),y=(255,250,50),g=(75,255,120),c=(50,225,255),b=(70,110,255),v=(175,90,255),p=(255,95,225))
pat=["........","........","r.yg.bv.",".OY.CB.P","ro.gc.vp","R.YG.BV.",".oy.cb.p","RO.GC.VP"]
for r in range(8 if PAGE==1 else 0):
  for c in range(8):
    rc=(px+c*ppx,round(py+r*ppy),pw,ph); L.PADS.append(dict(name="PAD-%d"%(r*8+c+1),rect=rc)); ctl.append(("PAD-%d"%(r*8+c+1),rc))
# knobs + displays
kx=[14+112+i*225 for i in range(8)]; L.QLINK_PX=138; L.QLINKS=[(x,1525) for x in kx]
L.DIAL=(1926,1489); L.DIAL_PX=204
L.OLED_WELLS=[(x-108,1389,216,60) for x in kx]
L.XFADER_SLOT=(2100,1438,386,20); L.XFADER_LABELS=[]
if PAGE==2: xt+=[(2070,1448,"A",G.font(34),"mm"),(2518,1448,"B",G.font(34),"mm")]
if PAGE==1:
  L.QLINKS=[];L.OLED_WELLS=[];G.knob_layers=lambda L:[]
  L.BEZEL=L.SCREEN_RECT=L.SLOPE=L.XFADER_SLOT=(-90,-90,4,4);L.XFADER_LABELS=[];kx=[]
if PAGE==3:
  L.QLINKS=[];L.OLED_WELLS=[];G.knob_layers=lambda L:[]; L.SLOPE=L.XFADER_SLOT=(-90,-90,4,4)
FL.CAP_SUBS={}
base,leg,labs=G.render(L); lit,leg2,_=G.render(L,lit=True)
off=G.finish(L,base,leg,labs+xt,False); on=G.finish(L,lit,leg2,labs+xt,True)

off.save(os.path.join(OUT,"page%d.png"%PAGE),optimize=True)
btn=[n for n,_ in ctl]
if PAGE==1:
  on.save(os.path.join(OUT,"page1_lit.png"),optimize=True)
  # a resting pad / track tile as grey texture; the app multiplies it by the colour the Force sends
  def tex(rc,name,rad):
    x,y,w,h=[int(v) for v in rc]; t=np.asarray(off.crop((x,y,x+w,y+h)).convert("L")).astype(float); t=np.clip(t/119*255,0,255)
    m=Image.new("L",(w*4,h*4),0); ImageDraw.Draw(m).rounded_rectangle([0,0,w*4-1,h*4-1],rad*4,fill=255); m=m.resize((w,h),Image.LANCZOS)
    im=Image.fromarray(t.astype("uint8")).convert("RGB"); im.putalpha(m); im.save(os.path.join(OUT,name))
  tex(L.PADS[0]["rect"],"pad.png",12)
  json.dump({"w":W,"h":H,"key":KEY,"controls":[[n]+[int(v) for v in r] for n,r in ctl]},open(os.path.join(OUT,"page1.json"),"w"))
elif PAGE==3:
  on.save(os.path.join(OUT,"page3_lit.png"),optimize=True)
  json.dump({"w":W,"h":H,"screen":list(L.SCREEN_RECT),"key":KEY,"controls":[[n]+[int(v) for v in r] for n,r in ctl]},open(os.path.join(OUT,"page3.json"),"w"))
else:
  cap=caps.slider(84,112,(226,226,228),(20,20,20)).rotate(90,expand=True); cap.save(os.path.join(OUT,"xcap.png"))
  json.dump({"w":W,"h":H,"screen":list(L.SCREEN_RECT),"qlinks":[[x,1525,138] for x in kx],"dial":[1926,1489,204],
    "oleds":[[x-108,1389,216,60] for x in kx],"key":KEY,"slot":list(L.XFADER_SLOT),"cap":[cap.width,cap.height]},open(os.path.join(OUT,"page2.json"),"w"))
print(PAGE,"ok",len(ctl))
