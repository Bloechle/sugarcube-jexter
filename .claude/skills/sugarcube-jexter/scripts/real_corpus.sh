#!/bin/bash
# real_corpus.sh [outDir] — real documents for a before/after comparison of the analysis and the reflow (not parser
# traps: that is fetch_wild_corpus.sh). Sparse clones, since codeload may be refused where git is not.
#   docling-project/docling tests/data/pdf/sources — arXiv papers, a newspaper, a handbook, a redbook, RTL, Korean
#   jsvine/pdfplumber examples/pdfs                 — reports and tables
#   mozilla/pdf.js TAMReview.pdf, franz.pdf          — a long review, a multilingual page
set -u
OUT=${1:-/tmp/real}; W=/tmp/_realsrc; mkdir -p "$OUT" "$W"; cd "$W"
sparse() { [ -d "$2" ] || git clone -q --depth 1 --filter=blob:none --sparse "https://github.com/$1" "$2"; (cd "$2" && git sparse-checkout set "$3"); }
sparse docling-project/docling docling tests/data/pdf/sources && cp docling/tests/data/pdf/sources/*.pdf "$OUT"/
sparse jsvine/pdfplumber pdfplumber examples/pdfs && for f in pdfplumber/examples/pdfs/*.pdf; do cp "$f" "$OUT/pp_$(basename "$f")"; done
for f in TAMReview.pdf franz.pdf; do curl -sL --max-time 60 -o "$OUT/js_$f" "https://raw.githubusercontent.com/mozilla/pdf.js/master/test/pdfs/$f"; done
for f in "$OUT"/*.pdf; do [ "$(head -c 5 "$f")" = "%PDF-" ] || rm -f "$f"; done
ls "$OUT" | wc -l
