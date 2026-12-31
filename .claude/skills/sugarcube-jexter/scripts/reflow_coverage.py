"""Which of a PDF's words a reflowable book lost: python3 reflow_coverage.py PDFS BOOKS

PDFS a folder of name.pdf, BOOKS one of name.epub (--to=epub-reflow). Per document: the share of the words poppler reads
(four letters or more) that the book shows neither as text nor in an alternative, and the most frequent of them. A few
per cent are running heads and labels drawn in their figures; more is a loss to look into. Right-to-left text is read in another
order by poppler and says nothing here.
"""
import glob, os, re, subprocess, sys, unicodedata, zipfile
from collections import Counter


def words(s):
    return Counter(re.findall(r"\w{4,}", unicodedata.normalize("NFKC", s).lower()))


pdfs, books = sys.argv[1:3]
for pdf in sorted(glob.glob(os.path.join(pdfs, "*.pdf"))):
    name = os.path.basename(pdf)[:-4]
    epub = os.path.join(books, name + ".epub")
    if not os.path.exists(epub):
        continue
    with zipfile.ZipFile(epub) as z:
        html = "".join(z.read(n).decode("utf8") for n in z.namelist() if re.search(r"/chapter-\d+\.xhtml$", n))
    page = subprocess.run(["pdftotext", pdf, "-"], capture_output=True).stdout.decode("utf8", "ignore")
    page = words(re.sub(r"-\n", "", page))
    alts = " ".join(re.findall(r'(?:alt|aria-label|alttext)="([^"]*)"', html))
    text = re.sub(r"<[^>]*>", lambda m: "" if re.match(r"</?(em|strong|a|sup|sub|span)\b", m[0]) else " ", html)
    lost = page - words(text) - words(alts)
    total = sum(page.values()) or 1
    print(f"{name[:36]:36} {total:7} words  {100 * sum(lost.values()) / total:5.1f} % lost  ", " ".join(w for w, _ in lost.most_common(8)))
