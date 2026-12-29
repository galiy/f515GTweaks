import sys,struct
path=sys.argv[1]; needle=sys.argv[2]
data=open(path,'rb').read()
def u4(o): return struct.unpack_from('<I',data,o)[0]
def u2(o): return struct.unpack_from('<H',data,o)[0]
def uleb(o):
    r=0;s=0
    while True:
        b=data[o];o+=1;r|=(b&0x7f)<<s
        if not b&0x80: return r,o
        s+=7
ss=u4(56); so=u4(60); ts=u4(64); to=u4(68); ps=u4(72); po=u4(76); fs=u4(80); fo=u4(84); ms=u4(88); mo=u4(92); cs=u4(96); co=u4(100)
strings=[]
for i in range(ss):
    o=u4(so+4*i); n,o=uleb(o); end=data.index(b'\0',o); strings.append(data[o:end].decode('utf-8','replace'))
types=[strings[u4(to+4*i)] for i in range(ts)]
mnames=[strings[u4(mo+8*i+4)] for i in range(ms)]
mclass=[types[u2(mo+8*i)] for i in range(ms)]
hits=[i for i,s in enumerate(strings) if needle in s]
print("needle idx",hits, [strings[i] for i in hits])
widths={0x0a:1,0x0b:1,0x0c:1,0x0d:1,0x0e:1,0x0f:1,0x10:1,0x11:1,0x12:1,0x13:2,0x14:3,0x15:2,0x1a:2,0x1b:3,0x22:2,0x28:1,0x29:2,0x2a:3,0x2b:3,0x2c:3,0x1f:2,0x20:2,0x21:2,0x23:2,0x24:3,0x25:3,0x26:3,0x27:1}
for op in list(range(0x32,0x3e))+list(range(0x44,0x52))+list(range(0x52,0x60))+list(range(0x60,0x6e))+list(range(0x90,0xd8)): widths[op]=2
for op in range(0x6e,0x79): widths[op]=3
for op in range(0xb0,0xd0): widths[op]=1
for op in range(0xd8,0xe3): widths[op]=2
for ci in range(cs):
    co_=co+32*ci; cn=types[u4(co_)]; cdo=u4(co_+24)
    if not cdo: continue
    p=cdo; sf,p=uleb(p); inf,p=uleb(p); dm,p=uleb(p); vm,p=uleb(p)
    for _ in range(sf+inf): _,p=uleb(p); _,p=uleb(p)
    for cnt in (dm,vm):
        idx=0
        for _ in range(cnt):
            diff,p=uleb(p); idx+=diff; acc,p=uleb(p); code,p=uleb(p)
            if not code: continue
            n=u4(code+12); base=code+16; W=[u2(base+2*i) for i in range(n)]
            i=0; found=False
            while i<n:
                w=W[i]; op=w&0xff; wd=widths.get(op,1)
                if op==0x1a:
                    sidx=W[i+1]
                    if sidx in hits: found=True
                elif op==0x1b:
                    sidx=W[i+1]|(W[i+2]<<16)
                    if sidx in hits: found=True
                i+=wd
            if found:
                print("REF", cn, mnames[idx])
