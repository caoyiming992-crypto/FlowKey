"""Create a separate CC BY-SA dictionary from a Kaikki English JSONL dump."""
import sys, json, sqlite3, pathlib
path=pathlib.Path("assets/slang.db")
db=sqlite3.connect(path)
db.executescript("""
DROP TABLE IF EXISTS slang;
CREATE TABLE slang (term TEXT COLLATE NOCASE, tags TEXT, gloss TEXT);
""")
with open(sys.argv[1],'rb') as data:
    for line in data:
        if b'"slang"' not in line and b'African-American' not in line and b'hip-hop' not in line:continue
        entry=json.loads(line)
        for meaning in entry.get("senses",[]):
            tags=meaning.get("tags",[])
            cats=[c['name'] for c in meaning.get("categories",[]) if type(c) is dict]
            aa=any('African-American' in cat for cat in cats)
            hip='hip-hop' in meaning.get('topics',[])
            gloss=meaning.get("glosses",[])
            if not gloss or not (aa or hip or "slang" in tags):continue
            labels=(['AAE'] if aa else [])+(['hip-hop'] if hip else [])+tags
            db.execute("INSERT INTO slang VALUES(?,?,?)",(entry['word'],' · '.join(labels),' / '.join(gloss)))
db.execute("CREATE INDEX by_term ON slang(term)")
print(db.execute("SELECT COUNT(*),COUNT(DISTINCT term),SUM(tags LIKE '%AAE%') FROM slang").fetchone())
db.commit()
db.execute("VACUUM")
db.close()
