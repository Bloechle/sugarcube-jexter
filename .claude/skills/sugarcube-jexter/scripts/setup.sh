#!/usr/bin/env bash
# One-shot toolchain for the jexter dev + fidelity loop. Installs everything the
# two facets need:
#   JDK 25 (java + javac)   — build jexter, run RenderPdf/RenderOcd/OcdFacts
#   PDFBox jar (you supply)  — the single reference rasterizer + the PDF parser
#   python: reportlab pypdf pikepdf svglib Pillow pymupdf   (GT synthesis + facts)
#   system: qpdf, poppler-utils  (pdftotext/pdffonts/pdfimages/pdftoppm)
#           wkhtmltoimage + xvfb (WebKit render of EPUB/XHTML candidates)
#           fonts: DejaVu (TTF), IPA Gothic (CJK -> CIDFontType2 embedding)
# See references/jdk-sandbox.md.
set -e

# ── JDK 25: Temurin, from GitHub ────────────────────────────────────────────────
if ! javac --release 25 --version >/dev/null 2>&1; then
  mkdir -p /opt/jdk25
  curl -fsSL "https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25%2B36/OpenJDK25U-jdk_x64_linux_hotspot_25_36.tar.gz" \
    | tar xz -C /opt/jdk25 --strip-components 1
  export JAVA_HOME=/opt/jdk25
  export PATH="$JAVA_HOME/bin:$PATH"
  { echo "export JAVA_HOME=$JAVA_HOME"; echo 'export PATH="$JAVA_HOME/bin:$PATH"'; } >> ~/.bashrc
fi
javac -version

# ── python deps (GT synthesis + structural facts) ───────────────────────────────
echo "== python deps =="
pip install --quiet --break-system-packages reportlab pypdf pikepdf svglib Pillow pymupdf || \
pip install --quiet reportlab pypdf pikepdf svglib Pillow pymupdf

# ── system tools (poppler facts + WebKit render + embedding fonts) ──────────────
echo "== system tools =="
APT="apt-get install -y -qq"
( sudo apt-get update -qq || apt-get update -qq ) >/dev/null 2>&1 || true
( sudo $APT qpdf poppler-utils wkhtmltopdf xvfb fonts-dejavu fonts-ipafont-gothic \
  || $APT qpdf poppler-utils wkhtmltopdf xvfb fonts-dejavu fonts-ipafont-gothic ) >/dev/null 2>&1 || \
  echo "  (note: install qpdf, poppler-utils, wkhtmltopdf, xvfb, fonts-dejavu, fonts-ipafont-gothic for full coverage)"

echo "== check =="
python3 -c "import reportlab,pypdf,pikepdf,svglib,PIL;print('  py libs ok')" 2>&1 || true
for t in javac qpdf pdftotext pdffonts pdfimages pdftoppm wkhtmltoimage; do
    command -v "$t" >/dev/null 2>&1 && echo "  $t ok" || echo "  $t MISSING"
done
echo
echo "Then set the two env vars for the OCD stages:"
echo "  export PDFBOX_JAR=/path/to/pdfbox-app-3_0_7.jar"
echo "  export JEXTER_CP=/path/to/jexter/target/classes"
