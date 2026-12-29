import sys,struct
path=sys.argv[1]; wantc=sys.argv[2]; wantm=sys.argv[3]
data=open(path,'rb').read()
def u4(o): return struct.unpack_from('<I',data,o)[0]
def u2(o): return struct.unpack_from('<H',data,o)[0]
def uleb(o):
    r=0;s=0
    while True:
        b=data[o];o+=1;r|=(b&0x7f)<<s
        if not b&0x80: return r,o
        s+=7
ss=u4(56); so=u4(60); ts=u4(64); to=u4(68); ps=u4(72); po=u4(76); ms=u4(88); mo=u4(92); cs=u4(96); co=u4(100)
strings=[]
for i in range(ss):
    o=u4(so+4*i); n,o=uleb(o); end=data.index(b'\0',o); strings.append(data[o:end].decode('utf-8','replace'))
types=[strings[u4(to+4*i)] for i in range(ts)]
methods=[(types[u2(mo+8*i)],strings[u4(mo+8*i+4)]) for i in range(ms)]
protos=[]
nulls=[0]*len(strings)
widths={0x0a:1,0x0b:1,0x0c:1,0x0d:1,0x0e:1,0x0f:1,0x10:1,0x11:1,0x12:1,0x13:2,0x14:3,0x15:2,0x1a:2,0x1b:3,0x22:2,0x28:1,0x29:2,0x2a:3,0x2b:3,0x2c:3,0x1f:2,0x20:2,0x21:2,0x23:2,0x24:3,0x25:3,0x26:3,0x27:1}
for op in list(range(0x32,0x3e))+list(range(0x44,0x52))+list(range(0x52,0x60))+list(range(0x60,0x6e))+list(range(0x90,0xd8)): widths[op]=2
for op in range(0x6e,0x79): widths[op]=3
for op in range(0xb0,0xd0): widths[op]=1
for op in range(0xd8,0xe3): widths[op]=2
def s16(x): return x-0x10000 if x&0x8000 else x
for ci in range(cs):
    co_=co+32*ci; cn=types[u4(co_)]
    if wantc not in cn: continue
    cdo=u4(co_+24)
    if not cdo: continue
    p=cdo; sf,p=uleb(p); inf,p=uleb(p); dm,p=uleb(p); vm,p=uleb(p)
    for _ in range(sf+inf): _,p=uleb(p); _,p=uleb(p)
    for cnt in (dm,vm):
        idx=0
        for _ in range(cnt):
            diff,p=uleb(p); idx+=diff; acc,p=uleb(p); code,p=uleb(p)
            cn2,mn=methods[idx]
            if mn!=wantm: continue
            print('METHOD',cn,mn,code)
            if not code: continue
            n=u4(code+12); base=code+16; W=[u2(base+2*i) for i in range(n)]
            i=0
            while i<n:
                w=W[i]; op=w&0xff; hi=w>>8; wd=widths.get(op,1)
                t=''
                if op==0x12: t=f"const/4 v{hi&0xf}, {hi>>4}"
                elif op==0x13: t=f"const/16 v{hi}, {W[i+1]}"
                elif op==0x1a: t=f"const-string v{hi}, {strings[W[i+1]]!r}"
                elif op==0x1b: t=f"const-string/jumbo v{hi}, {strings[W[i+1]|(W[i+2]<<16)]!r}"
                elif op==0x28: d=hi-0x100 if hi>=0x80 else hi; t=f"goto {i+d}"
                elif op==0x29: t=f"goto/16 {i+s16(W[i+1])}"
                elif 0x32<=op<=0x37: t=f"if-{['eq','ne','lt','ge','gt','le'][op-0x32]} v{hi&0xf}, v{hi>>4}, {i+s16(W[i+1])}"
                elif 0x38<=op<=0x3d: t=f"if-{['eqz','nez','ltz','gez','gtz','lez'][op-0x38]} v{hi}, {i+s16(W[i+1])}"
                elif op==0x1c: t=f"const-class v{hi}, {types[W[i+1]]}"
                elif op in (0x0a,0x0b,0x0c): t={0x0a:'move-result v',0x0b:'move-result-wide v',0x0c:'move-result-object v'}[op]+str(hi)
                elif op in (0x0e,0x0f,0x10,0x11): t={0x0e:'return-void',0x0f:'return v',0x10:'return-wide v',0x11:'return-object v'}[op]+(str(hi) if op!=0x0e else '')
                elif 0x6e<=op<=0x72:
                    mid=W[i+1]; t=f"invoke {methods[mid][0]}.{methods[mid][1]} ({op-0x6e})"
                elif 0x52<=op<=0x5f: t=f"field-op v{hi&0xf} f#{W[i+1]}"
                elif 0x60<=op<=0x6d: t=f"sget/sput v{hi} f#{W[i+1]}"
                else: t=f"op{op:02x} hi={hi} ex={W[i+1:i+wd]}"
                print(f"{i:4d}: {t}")
                i+=wd
