"""Draws the tablet app's two pages (approved layout) and writes the control map from the same numbers.
Run: python3 draw_pages.py 1 ; python3 draw_pages.py 2"""
import sys, json
import os
HERE=os.path.dirname(os.path.abspath(__file__)); ROOT=os.path.dirname(os.path.dirname(HERE)); OUT=os.path.join(ROOT,"android","assets")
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
def B(n,t,x,y,w,h,sub=None,cen=False,size=15):
    L.BUTTONS.append(dict(name=n,label=t,rect=(x,y,w,h),size=20 if cen else size,centred=cen,fs=FS)); ctl.append((n,(x,y,w,h)))
    if sub: xt.append((x+8*FS,y+h-10*FS,sub,G.font(11.5*FS),"lm"))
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
  B("MASTER","MASTER",RX,TY,RW,TH); B("STOP-ALL","STOP ALL",RX,TY+TP,RW,TH)
  for c in range(8):
    x=408+c*241; FL.LEGEND["TRACK-SELECT-%d"%(c+1)]=(215,213,205)
    B("TRACK-SELECT-%d"%(c+1),str(c+1),x,TY,229,TH,sel[c]); 
    B("TRACK-ASSIGN-%d"%(c+1),"",x,TY+TP,229,TH); xt.append((x+114,TY+TP+TH/2,asg[c],G.font(27),"mm"))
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
L.XFADER_SLOT=(2100,1480,386,20); L.XFADER_LABELS=[]
if PAGE==2: xt+=[(2070,1490,"A",G.font(34),"mm"),(2518,1490,"B",G.font(34),"mm")]
if PAGE==1:
  L.QLINKS=[];L.OLED_WELLS=[];G.knob_layers=lambda L:[]
  L.BEZEL=L.SCREEN_RECT=L.SLOPE=L.XFADER_SLOT=(-90,-90,4,4);L.XFADER_LABELS=[];kx=[]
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
  json.dump({"w":W,"h":H,"controls":[[n]+[int(v) for v in r] for n,r in ctl]},open(os.path.join(OUT,"page1.json"),"w"))
else:
  cap=caps.slider(84,112,(226,226,228),(20,20,20)).rotate(90,expand=True); cap.save(os.path.join(OUT,"xcap.png"))
  json.dump({"w":W,"h":H,"screen":list(L.SCREEN_RECT),"qlinks":[[x,1525,138] for x in kx],"dial":[1926,1489,204],
    "oleds":[[x-108,1389,216,60] for x in kx],"slot":list(L.XFADER_SLOT),"cap":[cap.width,cap.height]},open(os.path.join(OUT,"page2.json"),"w"))
print(PAGE,"ok",len(ctl))
