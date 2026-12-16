"""Build indexed, compact dictionaries for Chinese and English. Binary offsets are big-endian."""
import gzip, struct, math, itertools
from pathlib import Path
def bucket(key):
    # Three base-27 digits, zero for the end of a short spelling.
    if not key.isascii() or not key.islower() or not key.isalpha():
        raise ValueError(key)
    value=0
    for i in range(3):
        value=value*27+(ord(key[i])-96 if i<len(key) else 0)
    return value

def pack(path, entries, pinyin=False):
    data,offsets,pool=bytearray(),bytearray(),bytearray()
    location={}
    keys=sorted(entries)
    ranges=[0]*(27**3+1) if pinyin else []
    for key in keys:
        row=entries[key]
        offsets+=len(data).to_bytes(3,'big')
        words=sorted(row,key=row.get)[:240]
        if pinyin:
            ranges[bucket(key)+1]+=1
            key=key[3:]
        data+=key.encode()+b'\0'+bytes([len(words)])
        for word in words:
            if word not in location:
                location[word]=len(pool)
                b=word.encode()
                pool+=bytes([len(b)])+b
            if pinyin:
                cost,bits=row[word]
                data+=struct.pack('>H',max(0,min(65535,round(cost*100))))
                while bits>=128:
                    data.append(128|(bits&127))
                    bits>>=7
                data.append(bits)
            data+=location[word].to_bytes(3,'big')
    with path.open('wb') as file:
        file.write(struct.pack('>IIII',len(keys),len(data),len(pool),len(ranges)))
        if ranges:
            file.write(struct.pack('>%dI'%len(ranges),*itertools.accumulate(ranges)))
        file.write(offsets)
        file.write(data)
        file.write(pool)
def build(root,raw,assets):
    entries,follow={},{}
    def index(table,key,word,cost,bits=0):
        row=table.setdefault(key,{})
        if word not in row or row[word][0]>cost:row[word]=(cost,bits)
    unique=set()
    def add(word,parts,freq,custom=False):
        if not parts or sum(map(len,parts))>31 or len(word)!=len(parts):return
        unique.add(word)
        cost=math.log(25_000_000/freq)
        initial=tuple(p[0] for p in parts)
        full=tuple(parts)
        if len(parts)>1 and (custom or freq>40) and len(parts)<=5:
            variants=set(itertools.product(*[(p,p[0]) for p in parts]))
        else:variants={initial,full}
        for syls in variants:
            n,bits,short=0,0,0
            for i,part in enumerate(syls):
                n+=len(part)
                bits|=1<<(n-1)
                short+=part!=parts[i]
            if len(parts)==1 and short:continue
            index(entries,''.join(syls),word,cost+(5+short*.75 if short else 0),bits)
        for pos in range(1,len(word)):
            if pos<=5:index(follow,word[:pos],word[pos:],cost+10)
    with gzip.open(root/'tools/expanded.txt.gz','rt') as f:
        for line in f:
            word,freq,*parts=line.split()
            add(word,parts,float(freq)*.25)
    for line in raw.read_text('utf-16').splitlines():
        word,freq,form,*parts=line.split()
        if form=='0':add(word,parts,float(freq))
    for line in (root/'tools/common.txt').read_text().splitlines():
        word,freq,*parts=line.split()
        add(word,parts,float(freq),True)
    for line in (root/'tools/follows.txt').read_text().splitlines():
        key,*items=line.split()
        for i,s in enumerate(items):index(follow,key,s,i*.3)
    print('Chinese words',len(unique),'Pinyin keys',len(entries),'Continuation keys',len(follow))
    pack(assets.parent/'words.bin',entries,pinyin=True)
    pack(assets/'next.bin',follow)
    del entries,follow
    en={}
    for i,w in enumerate((root/'assets/english.txt').read_text().split()):
        if w in ('fuck','fucking','shit','bitch','porn','dick','ass','cunt'):continue
        for pos in range(1,len(w)):
            key=w[:pos]
            if len(en.get(key,{}))<26:index(en,key,w,5+i/100)
    for row in ('h have he has his how her here had him hello hey','c come can call com cause check chat could','hel hello help helpful helping','th the that this they there thanks','yo you your yours','wh what when where why who which'):
        key,*words=row.split()
        for rank,w in enumerate(words):index(en,key,w,rank/10)
    pack(assets/'english.bin',en)
