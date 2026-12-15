# Short original "system confirmed" chirp: two quick rising tones + soft air swoosh.
import numpy as np, subprocess, sys
sr=44100; T=1.6; n=int(sr*T); t=np.arange(n)/sr; L=np.zeros(n); R=np.zeros(n)
def tone(f0,f1,start,dur,amp,pan):
    s=int(start*sr); m=int(dur*sr); tt=np.arange(m)/sr
    f=f0+(f1-f0)*(tt/dur); ph=2*np.pi*np.cumsum(f)/sr
    y=(np.sin(ph)+0.25*np.sin(2*ph))*np.minimum(1,tt/0.004)*np.exp(-tt/(dur*0.5))*amp
    L[s:s+m]+=y*np.sqrt(1-pan); R[s:s+m]+=y*np.sqrt(pan)
tone(1400,1900,0.00,0.09,0.5,0.4)
tone(1900,2500,0.10,0.12,0.5,0.6)
# soft shimmer tail
for f,a in [(2637,0.12),(3520,0.08)]:
    tt=t; y=np.sin(2*np.pi*f*tt)*np.exp(-np.clip(tt-0.22,0,None)/0.35)*(tt>=0.22)*a
    L+=y; R+=np.roll(y,90)
rng=np.random.default_rng(3); nz=rng.standard_normal(n); N=np.fft.rfft(nz); fr=np.fft.rfftfreq(n,1/sr)
nz=np.fft.irfft(N*((fr>3000)&(fr<9000)),n); nz/=np.abs(nz).max()
sw=nz*np.exp(-((t-0.25)/0.12)**2)*0.08; L+=sw; R+=sw
irn=int(sr*1.0); ti=np.arange(irn)/sr
g=np.random.default_rng(9).standard_normal(irn)*np.exp(-ti/0.25); g/=np.sqrt((g**2).sum())
M=1<<int(np.ceil(np.log2(n+irn)))
conv=lambda x:np.fft.irfft(np.fft.rfft(x,M)*np.fft.rfft(g,M),M)[:n]
L=L+0.3*conv(L); R=R+0.3*conv(R)
st=np.stack([L,R],1); st/=np.abs(st).max(); st*=0.6
subprocess.run(["ffmpeg","-v","error","-y","-f","s16le","-ar",str(sr),"-ac","2","-i","-","-c:a","aac","-b:a","160k",sys.argv[1]],
               input=(st*32767).astype(np.int16).tobytes(),check=True)
