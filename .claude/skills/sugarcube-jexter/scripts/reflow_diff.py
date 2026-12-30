#!/usr/bin/env python3
"""reflow_diff.py BEFORE_DIR AFTER_DIR — what a change does to real documents, read off their reflow books.

Each dir holds <name>.html: the chapters of a reflow EPUB, one file a document (unzip -p x.epub 'OEBPS/chapter-*.xhtml').
Per document: headings gained and lost, paragraphs kept line by line, tables, and the words only one side has — a
space lost or found, a word dropped. Read the documents that moved where nothing should have: that is where a rule
learnt one document instead of a kind of page."""
import collections, glob, html, os, re, sys

def text(s):
    return html.unescape(re.sub(r'<[^>]+>', ' ', s.replace('<br/>', ' ')))

def heads(s):
    return [text(h).strip()[:40] for _, h in re.findall(r'<h([1-6])[^>]*>(.*?)</h\1>', s, re.S)]

before, after = sys.argv[1], sys.argv[2]
for b in sorted(glob.glob(os.path.join(before, '*.html'))):
    name = os.path.basename(b); a = os.path.join(after, name)
    if not os.path.exists(a): print(f'== {name}: no AFTER'); continue
    B, A = open(b, encoding='utf-8', errors='replace').read(), open(a, encoding='utf-8', errors='replace').read()
    hb, ha = heads(B), heads(A)
    wb, wa = collections.Counter(text(B).split()), collections.Counter(text(A).split())
    gone, new = list((wb - wa).elements()), list((wa - wb).elements())
    plus, minus = [h for h in ha if h not in hb], [h for h in hb if h not in ha]
    lines = (B.count('class="lines"'), A.count('class="lines"')); tables = (B.count('<table'), A.count('<table'))
    if not (plus or minus or gone or new or lines[0] != lines[1] or tables[0] != tables[1]): continue
    print(f'== {name}: headings +{len(plus)} -{len(minus)}, line by line {lines[0]}->{lines[1]}, tables {tables[0]}->{tables[1]}, words -{len(gone)} +{len(new)}')
    for tag, xs in (('+H', plus), ('-H', minus), ('+w', new), ('-w', gone)):
        if xs: print('  ', tag, xs[:10])
