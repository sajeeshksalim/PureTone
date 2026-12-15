# Original tech "system start-up" sound for PureTone (boot sequence + hum bed with UI beeps).
# Inspired by the general style of sci-fi assistant boot sounds; not a copy of any recording.
import numpy as np, subprocess, sys
sr=44100; T=30.0; n=int(sr*T); t=np.arange(n)/sr
rng=np.random.default_rng(11)
L=np.zeros(n); R=np.zeros(n)
def add(sig,start,pan=0.5,gain=1.0):
    s=int(start*sr); e=min(n,s+len(sig)); seg=sig[:e-s]*gain
    L[s:e]+=seg*np.sqrt(1-pan); R[s:e]+=seg*np.sqrt(pan)
def blip(f,dur=0.035,shape='sine'):
    tt=np.arange(int(dur*sr))/sr
    w=np.sin(2*np.pi*f*tt) if shape=='sine' else np.sign(np.sin(2*np.pi*f*tt))*0.35+np.sin(2*np.pi*f*tt)*0.65
    env=np.minimum(1,tt/0.002)*np.exp(-tt/(dur*0.45)); return w*env
# 1) power-on: soft low thump + airy click
tt=np.arange(int(0.6*sr))/sr
add(np.sin(2*np.pi*(55+60*np.exp(-tt*25))*tt)*np.exp(-tt/0.18),0.02,0.5,0.9)
nz=rng.standard_normal(int(0.05*sr))*np.exp(-np.arange(int(0.05*sr))/(0.008*sr))
add(np.convolve(nz,np.ones(6)/6,'same'),0.02,0.5,0.25)
# 2) digital data blips, accelerating 0.15 -> 1.1 s
scale=[1567.98,1760,2093,2349.3,2637,3136,3520]
tb=0.15
while tb<1.1:
    add(blip(rng.choice(scale),0.03,rng.choice(['sine','sq'])),tb,rng.uniform(0.15,0.85),0.22)
    tb+=0.11*np.exp(-(tb-0.15)*1.6)+0.03
# 3) rising scanning tone 2.0 -> 4.35 s (stepped, with shimmer)
dur=2.35; tt=np.arange(int(dur*sr))/sr
f=650+350*(tt/dur)**1.3
steps=np.floor(tt*12)/12; f+=18*np.sin(2*np.pi*3*steps)
ph=2*np.pi*np.cumsum(f)/sr
tone=(np.sin(ph)+0.3*np.sin(2*ph)+0.12*np.sin(3*ph))
am=0.7+0.3*np.sign(np.sin(2*np.pi*12*tt))*0.5+0.15
env=np.clip(tt/0.4,0,1)*np.clip((dur-tt)/0.08,0,1)*(0.35+0.65*(tt/dur))
add(tone*am*env,2.0,0.5,0.28)
# whoosh under the rise
nz=rng.standard_normal(len(tt)); N=np.fft.rfft(nz); fr=np.fft.rfftfreq(len(tt),1/sr)
nz=np.fft.irfft(N*((fr>800)&(fr<7000)),len(tt)); nz/=np.abs(nz).max()
add(nz*(tt/dur)**3*np.clip((dur-tt)/0.05,0,1),2.0,0.5,0.12)
# 4) lock-in chime at 4.4 s
for f0,dt,p in [(1318.5,0.0,0.4),(1975.5,0.09,0.6)]:
    tt2=np.arange(int(1.6*sr))/sr
    c=(np.sin(2*np.pi*f0*tt2)+0.3*np.sin(2*np.pi*f0*2.01*tt2))*np.exp(-tt2/0.45)*np.minimum(1,tt2/0.003)
    add(c,4.4+dt,p,0.22)
# 5) bed from 4.6 s: low hum + faint drone + UI beep clusters
bs=4.6; on=np.clip((t-bs)/0.8,0,1)
hum=(np.sin(2*np.pi*55*t)+0.5*np.sin(2*np.pi*110*t)+0.15*np.sin(2*np.pi*165*t))*(0.85+0.15*np.sin(2*np.pi*0.25*t))
dr=np.sin(2*np.pi*950*t+0.8*np.sin(2*np.pi*0.3*t))
air=rng.standard_normal(n); A=np.fft.rfft(air); fr=np.fft.rfftfreq(n,1/sr)
air=np.fft.irfft(A*((fr>2000)&(fr<9000))/1.0,n); air/=np.abs(air).max()
bed=on*(0.16*hum)
L+=bed+on*(0.012*dr+0.012*air); R+=bed+on*(0.012*dr*0.9+0.012*np.roll(air,500))
tb=5.4
while tb<26:
    k=rng.integers(2,5)
    for j in range(k):
        add(blip(rng.choice(scale)*rng.choice([1,2]),0.022),tb+j*0.065,rng.uniform(0.1,0.9),0.06)
    tb+=rng.uniform(1.8,3.2)
# small reverb for space
irn=int(sr*1.6); ti=np.arange(irn)/sr
def ir(seed):
    g=np.random.default_rng(seed).standard_normal(irn)*np.exp(-ti/0.35); g[:int(0.012*sr)]=0; return g/np.sqrt((g**2).sum())
def conv(x,h):
    m=len(x)+len(h); M=1<<int(np.ceil(np.log2(m))); return np.fft.irfft(np.fft.rfft(x,M)*np.fft.rfft(h,M),M)[:len(x)]
L=L+0.3*conv(L,ir(5)); R=R+0.3*conv(R,ir(6))
fade=np.ones(n); fo=int(4*sr); fade[-fo:]=np.linspace(1,0,fo)**2
st=np.stack([L*fade,R*fade],1); st/=np.abs(st).max(); st*=0.89
pcm=(st*32767).astype(np.int16).tobytes()
subprocess.run(["ffmpeg","-v","error","-y","-f","s16le","-ar",str(sr),"-ac","2","-i","-","-af","loudnorm=I=-18:TP=-1.5:LRA=14",
  "-ar","44100","-c:a","aac","-b:a","160k",sys.argv[1]],input=pcm,check=True)
