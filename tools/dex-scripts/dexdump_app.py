import struct, sys

data=open(sys.argv[1],'rb').read()
def u4(o): return struct.unpack_from('<I',data,o)[0]
def u2(o): return struct.unpack_from('<H',data,o)[0]
def u1(o): return data[o]
def uleb(o):
    r=0;s=0
    while True:
        b=data[o];o+=1;r|=(b&0x7f)<<s
        if not b&0x80: return r,o
        s+=7
str_size=u4(56); str_off=u4(60)
type_size=u4(64); type_off=u4(68)
proto_size=u4(72); proto_off=u4(76)
field_size=u4(80); field_off=u4(84)
method_size=u4(88); method_off=u4(92)
class_size=u4(96); class_off=u4(100)

strings=[]
for i in range(str_size):
    o=u4(str_off+4*i); n,o=uleb(o); end=data.index(b'\0',o)
    strings.append(data[o:end].decode('utf-8','replace'))
types=[strings[u4(type_off+4*i)] for i in range(type_size)]
protos=[]
for i in range(proto_size):
    o=proto_off+12*i; protos.append((strings[u4(o)],types[u4(o+4)],u4(o+8)))
fields=[]
for i in range(field_size):
    o=field_off+8*i; fields.append((types[u2(o)],types[u2(o+2)],strings[u4(o+4)]))
methods=[]
for i in range(method_size):
    o=method_off+8*i; ci=u2(o); pi=u2(o+2); ni=u4(o+4)
    methods.append((types[ci],protos[pi][0],strings[ni]))
def mref(idx):
    c,s,n=methods[idx]; return f"{c}->{n}"

W={}
def setw(lo,hi,w):
    for i in range(lo,hi+1): W[i]=w
for i in list(range(0x00,0x01))+list(range(0x04,0x05))+list(range(0x07,0x08))+list(range(0x0a,0x0e))+list(range(0x0f,0x13))+list(range(0x1d,0x1f))+list(range(0x21,0x22))+list(range(0x27,0x29))+list(range(0x7b,0x90))+list(range(0xb0,0xd0)):
    W[i]=1
for i in list(range(0x01,0x04))+list(range(0x05,0x07))+list(range(0x08,0x0a))+list(range(0x13,0x14))+list(range(0x15,0x1b))+list(range(0x1c,0x1d))+list(range(0x1f,0x21))+list(range(0x22,0x24))+list(range(0x29,0x2a))+list(range(0x2d,0x3e))+list(range(0x44,0x6e))+list(range(0x90,0xb0))+list(range(0xd0,0xe3))+[0xfe,0xff]:
    W[i]=2
for i in list(range(0x24,0x27))+list(range(0x2a,0x2d))+list(range(0x6e,0x73))+list(range(0x74,0x79))+list(range(0xfc,0xfe)):
    W[i]=3
W[0x18]=5; W[0xfa]=4; W[0xfb]=4
# defaults
for i in range(256):
    W.setdefault(i,1)

def s(v): return v
def s32(v): return v-0x100000000 if v>=0x80000000 else v

def disasm(code_off):
    if not code_off: return []
    regs=u2(code_off); ins=u2(code_off+2); tries=u2(code_off+6); dbg=u4(code_off+8); n=u4(code_off+12)
    p=code_off+16
    out=[]; i=0
    while i<n:
        w=u2(p+2*i); op=w&0xff; hi=w>>8
        ln=W.get(op,1)
        raw=[u2(p+2*(i+j)) for j in range(ln)]
        txt=f"{op:02x} "
        if op in (0x1a,0x1b): # const-string
            if op==0x1a: idx=raw[1]
            else: idx=raw[1]|(raw[2]<<16)
            txt+=f"v{hi&0xf}, {strings[idx]!r}"
        elif op in (0x6e,0x6f,0x70,0x71,0x72): # invoke-kind
            idx=raw[1]; txt+=f"{{{raw[2]:04x}}} {mref(idx)}"
        elif op in (0x74,0x75,0x76,0x77,0x78):
            idx=raw[1]; txt+=f"{{{raw[2]:04x}}} {mref(idx)}"
        elif op in (0x52,0x53,0x54,0x55,0x56,0x57,0x58,0x59,0x5a,0x5b,0x5c,0x5d,0x5e,0x5f):
            idx=raw[1]; f=fields[idx]; txt+=f"v{hi&0xf}, {f[0]}->{f[2]}"
        elif op in (0x60,0x61,0x62,0x63,0x64,0x65,0x66,0x67,0x68,0x69,0x6a,0x6b,0x6c,0x6d):
            idx=raw[1]; f=fields[idx]; txt+=f"v{hi&0xf}, {f[0]}->{f[2]}"
        elif op in (0x12,): # const/4
            v=hi&0xf; v=v-16 if v>=8 else v; txt+=f"v{hi>>4}, {v}"
        elif op in (0x13,0x15,0x16,0x19):
            v=raw[1]; txt+=f"v{hi}, {s32(v)}"
        elif op in (0x14,0x17):
            v=raw[1]|(raw[2]<<16); txt+=f"v{hi}, {s32(v)}"
        elif op in (0x22,0x1c,0x20,0x1f):
            txt+=f"v{hi}, {types[raw[1]]}"
        elif op in (0x28,0x29,0x2a):
            d=hi if op==0x28 else (raw[1] if op==0x29 else (raw[1]|(raw[2]<<16)))
            if d>=0x8000: d-=0x10000
            txt+=f"{i+d:+d}"
        elif op in (0x32,0x33,0x34,0x35,0x36,0x37):
            d=raw[1]; txt+=f"v{hi&0xf}, v{hi>>4}, {i+(d if d<0x8000 else d-0x10000):+d}"
        elif op in (0x38,0x39,0x3a,0x3b,0x3c,0x3d):
            d=raw[1]; txt+=f"v{hi}, {i+(d if d<0x8000 else d-0x10000):+d}"
        elif op in (0x01,0x02,0x03,0x04,0x05,0x06,0x07,0x08,0x09,0x0a,0x0b,0x0c,0x0d):
            txt+=f"v{hi&0xf}, v{hi>>4}"
        elif op in (0x0f,0x10,0x11): txt+=f"v{hi}"
        elif op==0x0e: txt+=""
        elif op in (0x2b,0x2c):
            txt+=f"v{hi}, switch@{i+s32(raw[1])}"
        else:
            txt+=" ".join(f"{r:04x}" for r in raw)
        out.append((i,txt))
        i+=ln
    return out

# find class
for ci in range(class_size):
    o=class_off+32*ci
    cidx=u4(o); cname=types[cidx]
    if ("HardkeyApplication" not in cname and "HardkeyService" not in cname): continue
    cdo=u4(o+24)
    print("CLASS",cname)
    if not cdo: continue
    p=cdo
    sf,p=uleb(p); inf,p=uleb(p); dm,p=uleb(p); vm,p=uleb(p)
    print(" fields",sf,inf,"methods",dm,vm)
    def read_methods(cnt):
        global p
        idx=0
        for _ in range(cnt):
            diff,p=uleb(p); idx+=diff
            acc,p=uleb(p)
            co,p=uleb(p)
            c,s_,n=methods[idx]
            print(" METHOD",n, "code",co)
            for addr,t in disasm(co): print(f"   {addr:4d}: {t}")
    # skip fields
    for _ in range(sf+inf):
        _,p=uleb(p); _,p=uleb(p)
    read_methods(dm); read_methods(vm)
