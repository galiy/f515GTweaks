import sys,struct
p=sys.argv[1]; data=open(p,'rb').read()
def u4(o): return struct.unpack_from('<I',data,o)[0]
def u2(o): return struct.unpack_from('<H',data,o)[0]
def uleb(o):
    r=0;s=0
    while True:
        b=data[o];o+=1;r|=(b&0x7f)<<s
        if not b&0x80: return r,o
        s+=7
ss=u4(56); so=u4(60); ts=u4(64); to=u4(68); fs=u4(80); fo=u4(84); cs=u4(96); co=u4(100)
strings=[]
for i in range(ss):
    o=u4(so+4*i); n,o=uleb(o); end=data.index(b'\0',o); strings.append(data[o:end].decode('utf-8','replace'))
types=[strings[u4(to+4*i)] for i in range(ts)]
fields=[(types[u2(fo+8*i)],types[u2(fo+8*i+2)],strings[u4(fo+8*i+4)]) for i in range(fs)]
want=sys.argv[2]
for ci in range(cs):
    o=co+32*ci; cname=types[u4(o)]
    if want not in cname: continue
    cdo=u4(o+24); print("CLASS",cname,"data",cdo)
    print(" fields:", [f"{f[0]} {f[1]} {f[2]}" for f in fields if f[0]==cname][:60])
