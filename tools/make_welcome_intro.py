import numpy as np, subprocess, sys
sr=48000; T=8.6; n=int(sr*T); t=np.arange(n)/sr
rng=np.random.default_rng(7)
L=np.zeros(n); R=np.zeros(n)
def env(a,b,shape=2.0):
    e=np.clip((t-a)/(b-a),0,1); return e**shape
hit=4.0
# 1) sub-bass swell rising 34->52 Hz into the hit
f=34+18*env(0,hit,1.5); ph=2*np.pi*np.cumsum(f)/sr
gate=np.clip((hit+0.03-t)/0.06,0,1)
sub=(np.sin(ph)+0.55*np.sin(2*ph)+0.2*np.sin(3*ph))*env(0.2,hit,2.2)*gate
# 2) airy whoosh: noise through a moving band-pass, panned left->right
noise=rng.standard_normal(n)
N=np.fft.rfft(noise); fr=np.fft.rfftfreq(n,1/sr)
def bandnoise(lo,hi):
    m=((fr>lo)&(fr<hi)).astype(float); return np.fft.irfft(N*m,n)
lowb=bandnoise(150,900); midb=bandnoise(900,3500); hib=bandnoise(3500,12000)
k=env(0.3,hit,1.0)
whoosh=(lowb*(1-k)+midb*k*0.8+hib*k**3*0.6)*env(0.3,hit,2.5)*gate
whoosh/=np.abs(whoosh).max()+1e-9
pan=env(0.3,hit,1.0)
# 3) shimmer: high chord, slightly detuned per side
notes=[587.33,880.0,1174.66,1318.51,1760.0]
shL=sum(np.sin(2*np.pi*(f0*1.0015)*t+i) for i,f0 in enumerate(notes))
shR=sum(np.sin(2*np.pi*(f0*0.9985)*t+2*i) for i,f0 in enumerate(notes))
trem=0.75+0.25*np.sin(2*np.pi*5.5*t)
shenv=env(1.4,hit,2.0)*gate+np.exp(-np.clip(t-hit,0,None)/1.6)*(1-gate)
shL*=trem*shenv/len(notes); shR*=trem*shenv/len(notes)
# 4) the hit: low boom + warm chord bloom
th=np.clip(t-hit,0,None); on=(t>=hit)
boom=np.sin(2*np.pi*(46+30*np.exp(-th*9))*th)*np.exp(-th/1.3)*on
chord=[73.42,110.0,146.83,185.0,220.0,293.66]
padL=np.zeros(n); padR=np.zeros(n)
for i,f0 in enumerate(chord):
    for h,a in [(1,1),(2,.45),(3,.22),(4,.12)]:
        padL+=a*np.sin(2*np.pi*f0*h*1.002*th+i)
        padR+=a*np.sin(2*np.pi*f0*h*0.998*th+2*i)
attack=np.clip(th/0.03,0,1)**2
pe=attack*np.exp(-th/2.2)*on
padL*=pe/len(chord); padR*=pe/len(chord)
L=0.7*sub+0.6*whoosh*(1-pan)+0.35*shL+1.0*boom+0.8*padL
R=0.7*sub+0.6*whoosh*pan+0.35*shR+1.0*boom+0.8*padR
# hall reverb: decorrelated exponentially decaying noise IR
irn=int(sr*3.2); ti=np.arange(irn)/sr
def ir(seed):
    g=np.random.default_rng(seed).standard_normal(irn)*np.exp(-ti/0.75)
    g[:int(sr*0.02)]=0; return g/np.sqrt((g**2).sum())
def conv(x,h):
    m=len(x)+len(h); M=1<<int(np.ceil(np.log2(m)))
    return np.fft.irfft(np.fft.rfft(x,M)*np.fft.rfft(h,M),M)[:len(x)]
wetL=conv(L,ir(1)); wetR=conv(R,ir(2))
L=L+0.55*wetL; R=R+0.55*wetR
# fade in/out
fade=np.ones(n); fi=int(0.05*sr); fo=int(1.2*sr)
fade[:fi]=np.linspace(0,1,fi); fade[-fo:]=np.linspace(1,0,fo)**2
st=np.stack([L*fade,R*fade],1)
st/=np.abs(st).max(); st*=0.89
pcm=(st*32767).astype(np.int16).tobytes()
p=subprocess.run(["ffmpeg","-v","error","-y","-f","s16le","-ar",str(sr),"-ac","2","-i","-",
  "-af","loudnorm=I=-16:TP=-1.5:LRA=11","-ar","48000","-c:a","aac","-b:a","192k",sys.argv[1]],input=pcm)
