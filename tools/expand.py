"""Refresh redistributable data. Requires jieba==0.42.1 pypinyin==0.55.0 wordfreq==3.1.1."""
import gzip, re, importlib.util
from pathlib import Path
from pypinyin import lazy_pinyin
from wordfreq import top_n_list

root=Path(__file__).resolve().parents[1]
jieba=Path(importlib.util.find_spec('jieba').origin).parent/'dict.txt'
with gzip.open(root/'tools/expanded.txt.gz','wt',encoding='utf-8') as out:
    for line in jieba.open(encoding='utf-8'):
        word,count,pos=line.split()
        if int(count)<5 or not re.fullmatch('[一-龥]{2,8}',word):continue
        parts=lazy_pinyin(word)
        if len(word)==len(parts) and all(re.fullmatch('[a-z]+',p) for p in parts):
            print(word,count,*parts,file=out)
words=[w for w in top_n_list('en',50000) if re.fullmatch("[a-z][a-z']{1,22}",w)]
with (root/'assets/english.txt').open('w') as out:
    print(' '.join(words),file=out)
print('English:',len(words))
