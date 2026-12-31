# Extracts logical partitions from the "super" partition of an Android system image.
# usage: split-super.py IMAGE OUT_DIR [PARTITION...]
import struct,sys,os
img,out=sys.argv[1:3]; want=sys.argv[3:]
f=open(img,'rb')
def copy(off,size,dst):
    f.seek(off); fd=dst
    while size>0:
        b=f.read(min(size,1<<24))
        if not b: raise SystemExit('short read')
        fd.write(b); size-=len(b)
f.seek(512); h=f.read(92); assert h[:8]==b'EFI PART'
lba,n,sz=struct.unpack('<QII',h[72:88]); f.seek(lba*512); t=f.read(n*sz)
for i in range(n):
    e=t[i*sz:(i+1)*sz]
    if e[:16]==bytes(16): continue
    a,b=struct.unpack('<QQ',e[32:48]); name=e[56:128].decode('utf-16le').rstrip('\0')
    print('gpt',name,a*512,(b-a+1)*512)
    if name!='super':continue
    base=a*512; f.seek(base+4096); g=f.read(64)
    assert struct.unpack('<I',g[:4])[0]==0x616c4467
    # geometry copies at 4096 and 8192, metadata after them
    f.seek(base+4096*3); m=f.read(65536)
    assert struct.unpack('<I',m[:4])[0]==0x414C5030
    hs=struct.unpack('<I',m[8:12])[0]
    (po,pn,ps,eo,en,es)=struct.unpack('<6I',m[80:104])
    T=m[hs:]
    for p in range(pn):
        r=T[po+p*ps:][:ps]; nm=r[:36].rstrip(b'\0').decode(); assert nm.replace('_','').replace('-','').isalnum()
        at,fe,ne,gr=struct.unpack('<4I',r[36:52])
        if not ne or (want and nm not in want): continue
        with open(os.path.join(out,nm+'.img'),'wb') as d:
            for x in range(fe,fe+ne):
                ns,ty,td,ts=struct.unpack('<QIQI',T[eo+x*es:][:24])
                if ty==0: copy(base+td*512,ns*512,d)
                else: d.seek(ns*512,1)
        print('lp',nm,os.path.getsize(os.path.join(out,nm+'.img')))
