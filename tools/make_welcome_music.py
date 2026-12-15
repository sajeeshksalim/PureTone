# Original premium "welcome" music bed for PureTone (G minor, ~18 s). Not a copy of any brand sound.
import numpy as np, subprocess, sys
sr=44100; T=18.0; n=int(sr*T); t=np.arange(n)/sr
def mtof(m): return 440*2**((m-69)/12)
G,A,Bb,C,D,Eb,F=55,57,58,48,50,51,53  # G3=55 etc.
# chords (midi), start time, length
chords=[
 ([43,50,55,58,62,67],0.6,3.4),   # Gm
 ([39,46,50,55,58,62],3.6,3.2),   # Ebmaj7
 ([46,53,58,60,62,65],6.4,3.0),   # Bb add9
 ([36,48,55,58,63,62+12],9.0,3.2),# Cm9
 ([43,50,55,57,58,62,67],11.8,6.2),# Gm add9 (resolve)
]
L=np.zeros(n); R=np.zeros(n)
def envelope(start,length,att=1.2,rel=1.6):
    e=np.zeros(n); s=int(start*sr); e_=int((start+length+rel)*sr); e_=min(e_,n)
    tt=t[s:e_]-start
    a=np.clip(tt/att,0,1); a=a*a*(3-2*a)
    r=np.clip((start+length+rel-t[s:e_]-0)/rel,0,1); r=np.where(tt>length, np.clip(1-(tt-length)/rel,0,1),1.0)
    e[s:e_]=a*r; return e
def warm_tone(f0,detune):
    # band-limited soft saw (odd+even partials with 1/k^1.4 rolloff, low-passed feel)
    y=np.zeros(n)
    kmax=int(min(14, 3500/f0))
    for k in range(1,kmax+1):
        y+=np.sin(2*np.pi*f0*detune*k*t + k*0.7)/k**1.45
    return y
for notes,st,ln in chords:
    e=envelope(st,ln)
    for i,m in enumerate(notes):
        f=mtof(m); g=0.45 if m<48 else 0.6
        L+=e*g*warm_tone(f,1.0+0.0018*((i%3)-1))*0.35
        R+=e*g*warm_tone(f,1.0-0.0018*((i%3)-1))*0.35
# high shimmer: held G5 + D6 with gentle vibrato, swelling in
sh_env=np.clip((t-1.0)/4.0,0,1)**1.5*np.clip((T-1.0-t)/4.0,0,1)
vib=1+0.0025*np.sin(2*np.pi*4.8*t)
for f,g,ph in [(mtof(79),0.10,0),(mtof(86),0.06,1.3),(mtof(91),0.03,2.1)]:
    L+=sh_env*g*np.sin(2*np.pi*f*np.cumsum(vib)/sr+ph)
    R+=sh_env*g*np.sin(2*np.pi*f*1.0012*np.cumsum(vib)/sr+ph+0.5)
# sub bass following roots
for root,st,ln in [(31,0.6,3.4),(27,3.6,3.2),(34,6.4,3.0),(24,9.0,3.2),(31,11.8,6.2)]:
    e=envelope(st,ln,att=0.8,rel=1.2); f=mtof(root+12)
    s=np.sin(2*np.pi*f*t)+0.3*np.sin(4*np.pi*f*t)
    L+=e*0.16*s; R+=e*0.16*s
# soft heartbeat pulse (premium, felt more than heard) 66 bpm, 3.6..11.8 s
beat=60/66
for k in range(int((11.8-3.6)/beat)+1):
    t0=3.6+k*beat; th=t-t0; on=(th>=0)&(th<0.6)
    p=np.sin(2*np.pi*(52+25*np.exp(-th*30))*th)*np.exp(-th*9)*on
    L+=0.12*p; R+=0.12*p
# bells: opening G5-D6-G6, closing D6-G6-Bb6-D7 sparkle
def bell(f0,t0,amp,pan):
    th=t-t0; on=th>=0; y=np.zeros(n)
    for ratio,a,dec in [(1,1,2.6),(2.0,0.45,1.8),(2.76,0.35,1.2),(5.4,0.18,0.7),(8.93,0.08,0.4)]:
        y+=a*np.sin(2*np.pi*f0*ratio*th)*np.exp(-np.clip(th,0,None)/dec)
    y*=on*np.clip(th/0.004,0,1); return y*amp*(1-pan), y*amp*pan
for f,t0,pan in [(mtof(79),0.15,0.35),(mtof(86),0.45,0.55),(mtof(91),0.75,0.65)]:
    l,r=bell(f,t0,0.34,pan); L+=l; R+=r
for f,t0,pan in [(mtof(86),12.0,0.4),(mtof(91),12.25,0.6),(mtof(94),12.5,0.45),(mtof(98),12.8,0.55)]:
    l,r=bell(f,t0,0.2,pan); L+=l; R+=r
# hall reverb
irn=int(sr*3.0); ti=np.arange(irn)/sr
def ir(seed):
    g=np.random.default_rng(seed).standard_normal(irn)*np.exp(-ti/0.7)
    # darken the tail
    G_=np.fft.rfft(g); fr=np.fft.rfftfreq(irn,1/sr); G_*=1/(1+(fr/5000)**2); g=np.fft.irfft(G_,irn)
    g[:int(sr*0.018)]=0; return g/np.sqrt((g**2).sum())
def conv(x,h):
    m=len(x)+len(h); M=1<<int(np.ceil(np.log2(m)))
    return np.fft.irfft(np.fft.rfft(x,M)*np.fft.rfft(h,M),M)[:len(x)]
L=L+0.45*conv(L,ir(3)); R=R+0.45*conv(R,ir(4))
fade=np.ones(n); fo=int(2.5*sr); fade[-fo:]=np.linspace(1,0,fo)**2; fade[:int(0.01*sr)]=np.linspace(0,1,int(0.01*sr))
st=np.stack([L*fade,R*fade],1); st/=np.abs(st).max(); st*=0.89
pcm=(st*32767).astype(np.int16).tobytes()
subprocess.run(["ffmpeg","-v","error","-y","-f","s16le","-ar",str(sr),"-ac","2","-i","-",
  "-af","loudnorm=I=-17:TP=-1.5:LRA=9","-ar","44100","-c:a","aac","-b:a","192k",sys.argv[1]],input=pcm,check=True)
