#!/bin/bash
# Cross-check the untested masked ports (PHP, Ruby, Java, C#, Rust, Swift, Kotlin)
# against the verified Python port. Runs on the app repo's build job from a
# throwaway branch; clones the site repo's masked-ports branch.
W=/tmp/ports-ci
rm -rf "$W"; mkdir -p "$W" out
cd "$W"
git clone --depth 1 --branch masked-ports https://github.com/getcombcode/getcombcode.github.io.git site 2>&1 | tail -1
cd site/ports
PY=python3
$PY -m pip install --quiet pillow

REF=$W/ref; mkdir -p "$REF"
$PY python/prism.py encode --text "Hello" --size 0 --ecc 1 --out "$REF/color.png" --symbols "$REF/color.json"
$PY python/prism.py encode --text "Hello" --size 0 --ecc 1 --mode bw --out "$REF/bw.png" --symbols "$REF/bw.json"
BIG="Pack my box with five dozen liquor jugs. The quick brown fox jumps over 13 lazy dogs 0123456789."
$PY python/prism.py encode --text "$BIG" --size 2 --ecc 2 --out "$REF/big.png" --symbols "$REF/big.json"
curl -sL "https://raw.githubusercontent.com/getcombcode/getcombcode.github.io/fa8cdfe/ports/python/prism.py" -o "$W/old_prism.py"
$PY "$W/old_prism.py" encode --text "Hello" --size 0 --ecc 1 --out "$REF/oldfmt.png"

cat > "$W/sumjson.py" <<'EOF'
import json, sys
a = json.load(open(sys.argv[1])); b = json.load(open(sys.argv[2]))
if a["symbols"] == b["symbols"]:
    print("OK")
else:
    n = sum(1 for x, y in zip(a["symbols"], b["symbols"]) if x != y)
    print("MISMATCH %d cells differ (of %d)" % (n, len(a["symbols"])))
EOF

cat > "$W/cellcheck.py" <<'EOF'
# Compare a rendered PNG against a reference symbol grid at cell centres.
import importlib.util, json, sys
import numpy as np
from PIL import Image
spec = importlib.util.spec_from_file_location("prism", "python/prism.py")
prism = importlib.util.module_from_spec(spec)
spec.loader.exec_module(prism)
img, refj = sys.argv[1], sys.argv[2]
ref = json.load(open(refj))
lay = prism.layout(ref["size"])
a = np.asarray(Image.open(img).convert("RGB")).astype(int)
syms = ref["symbols"]
bad = 0
for c in lay.cells:
    x = int((c.x + prism.Q) * 12)
    y = int((c.y + prism.Q) * 12)
    px = a[y, x]
    d = [((px[0]-p[0])**2 + (px[1]-p[1])**2 + (px[2]-p[2])**2) for p in prism.PAL] + [px.dot(px)]
    s = int(np.argmin(d))
    if s != syms[c.index]:
        bad += 1
print("OK" if bad == 0 else "MISMATCH %d cells differ" % bad)
EOF

RESULTS="$W/results.txt"; : > "$RESULTS"
note() { echo "$1: $2" | tee -a "$RESULTS"; }

common_check() {
  # $1 name, $2 colour png, $3 bw png, $4 symbols json or "-"
  local bad=0
  if [ "$4" != "-" ]; then
    [ "$($PY "$W/sumjson.py" "$4" "$REF/color.json")" = "OK" ] || { bad=1; echo "$1 colour symbols differ"; }
  else
    [ "$($PY "$W/cellcheck.py" "$2" "$REF/color.json")" = "OK" ] || { bad=1; echo "$1 colour cells differ"; }
  fi
  [ "$($PY python/prism.py decode "$2" 2>/dev/null)" = "Hello" ] || { bad=1; echo "$1 colour png not readable by python"; }
  [ "$($PY python/prism.py decode "$3" 2>/dev/null)" = "Hello" ] || { bad=1; echo "$1 bw png not readable by python"; }
  return $bad
}

echo "=== toolchains ==="
php -v 2>/dev/null | head -1; ruby -v; javac -version; dotnet --version; cargo --version

#### PHP
if command -v php >/dev/null; then
  L=php; ok=1
  php php/prism.php encode --text "Hello" --size 0 --ecc 1 --out "$W/php_c.png" --symbols "$W/php_c.json" || ok=0
  php php/prism.php encode --text "Hello" --size 0 --ecc 1 --mode bw --out "$W/php_b.png" --symbols "$W/php_b.json" || ok=0
  common_check PHP "$W/php_c.png" "$W/php_b.png" "$W/php_c.json" || ok=0
  [ "$(php php/prism.php decode "$REF/color.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "php decode colour failed"; }
  [ "$(php php/prism.php decode "$REF/bw.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "php decode bw failed"; }
  php php/prism.php decode "$REF/oldfmt.png" >/dev/null 2>&1 && { ok=0; echo "php accepted old code"; }
  note PHP $([ $ok = 1 ] && echo PASS || echo FAIL)
fi

#### Ruby
if command -v ruby >/dev/null; then
  ok=1
  ruby ruby/prism.rb encode --text "Hello" --size 0 --ecc 1 --out "$W/rb_c.png" --symbols "$W/rb_c.json" || ok=0
  ruby ruby/prism.rb encode --text "Hello" --size 0 --ecc 1 --mode bw --out "$W/rb_b.png" --symbols "$W/rb_b.json" || ok=0
  common_check Ruby "$W/rb_c.png" "$W/rb_b.png" "$W/rb_c.json" || ok=0
  [ "$(ruby ruby/prism.rb decode "$REF/color.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "ruby decode colour failed"; }
  [ "$(ruby ruby/prism.rb decode "$REF/bw.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "ruby decode bw failed"; }
  ruby ruby/prism.rb decode "$REF/oldfmt.png" >/dev/null 2>&1 && { ok=0; echo "ruby accepted old code"; }
  note Ruby $([ $ok = 1 ] && echo PASS || echo FAIL)
fi

#### Java
if command -v javac >/dev/null; then
  ok=1
  mkdir -p "$W/jclasses"
  javac -d "$W/jclasses" java/src/*.java || ok=0
  java -cp "$W/jclasses" PrismCli encode --text "Hello" --size 0 --ecc 1 --out "$W/j_c.png" --symbols "$W/j_c.json" || ok=0
  java -cp "$W/jclasses" PrismCli encode --text "Hello" --size 0 --ecc 1 --mode 1 --out "$W/j_b.png" --symbols "$W/j_b.json" || ok=0
  common_check Java "$W/j_c.png" "$W/j_b.png" "$W/j_c.json" || ok=0
  [ "$(java -cp "$W/jclasses" PrismCli decode "$REF/color.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "java decode colour failed"; }
  [ "$(java -cp "$W/jclasses" PrismCli decode "$REF/bw.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "java decode bw failed"; }
  java -cp "$W/jclasses" PrismCli decode "$REF/oldfmt.png" >/dev/null 2>&1 && { ok=0; echo "java accepted old code"; }
  note Java $([ $ok = 1 ] && echo PASS || echo FAIL)
fi

#### C#
if command -v dotnet >/dev/null; then
  ok=1
  (cd csharp && dotnet build -c Release -o "$W/csbuild" >/dev/null 2>&1) || ok=0
  dotnet "$W/csbuild/prism.dll" encode --text "Hello" --size 0 --ecc 1 -o "$W/cs_c.png" || ok=0
  dotnet "$W/csbuild/prism.dll" encode --text "Hello" --size 0 --ecc 1 --mode bw -o "$W/cs_b.png" || ok=0
  common_check CSharp "$W/cs_c.png" "$W/cs_b.png" - || ok=0
  [ "$(dotnet "$W/csbuild/prism.dll" decode "$REF/color.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "cs decode colour failed"; }
  [ "$(dotnet "$W/csbuild/prism.dll" decode "$REF/bw.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "cs decode bw failed"; }
  dotnet "$W/csbuild/prism.dll" decode "$REF/oldfmt.png" >/dev/null 2>&1 && { ok=0; echo "cs accepted old code"; }
  note CSharp $([ $ok = 1 ] && echo PASS || echo FAIL)
fi

#### Rust
if command -v cargo >/dev/null; then
  ok=1
  (cd rust && cargo build --release --quiet 2>&1 | tail -2) || ok=0
  ./rust/target/release/prism encode --text "Hello" --size 0 --ecc 1 --out "$W/rs_c.png" --symbols "$W/rs_c.json" || ok=0
  ./rust/target/release/prism encode --text "Hello" --size 0 --ecc 1 --mode bw --out "$W/rs_b.png" --symbols "$W/rs_b.json" || ok=0
  common_check Rust "$W/rs_c.png" "$W/rs_b.png" "$W/rs_c.json" || ok=0
  [ "$(./rust/target/release/prism decode "$REF/color.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "rust decode colour failed"; }
  [ "$(./rust/target/release/prism decode "$REF/bw.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "rust decode bw failed"; }
  ./rust/target/release/prism decode "$REF/oldfmt.png" >/dev/null 2>&1 && { ok=0; echo "rust accepted old code"; }
  note Rust $([ $ok = 1 ] && echo PASS || echo FAIL)
fi

#### Kotlin
if ! command -v kotlinc >/dev/null; then
  curl -sL -o /tmp/k.zip https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip && unzip -q /tmp/k.zip -d /tmp
  export PATH=/tmp/kotlinc/bin:$PATH
fi
if command -v kotlinc >/dev/null; then
  ok=1
  (cd kotlin && kotlinc Main.kt Prism.kt PrismCards.kt PrismIssuers.kt PrismParts.kt PrismSecure.kt -include-runtime -d "$W/kt.jar" 2>&1 | tail -3) || ok=0
  java -jar "$W/kt.jar" encode --text "Hello" --size 0 --ecc 1 --out "$W/kt_c.png" --symbols "$W/kt_c.json" || ok=0
  java -jar "$W/kt.jar" encode --text "Hello" --size 0 --ecc 1 --mode bw --out "$W/kt_b.png" --symbols "$W/kt_b.json" || ok=0
  common_check Kotlin "$W/kt_c.png" "$W/kt_b.png" "$W/kt_c.json" || ok=0
  [ "$(java -jar "$W/kt.jar" decode "$REF/color.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "kotlin decode colour failed"; }
  [ "$(java -jar "$W/kt.jar" decode "$REF/bw.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "kotlin decode bw failed"; }
  java -jar "$W/kt.jar" decode "$REF/oldfmt.png" >/dev/null 2>&1 && { ok=0; echo "kotlin accepted old code"; }
  note Kotlin $([ $ok = 1 ] && echo PASS || echo FAIL)
fi

#### Swift
if ! command -v swiftc >/dev/null; then
  . /etc/os-release
  SV=6.0.3
  UF="ubuntu${VERSION_ID}"
  UD="ubuntu$(printf '%s' "$VERSION_ID" | tr -d .)"
  curl -sL -o /tmp/swift.tar.gz "https://download.swift.org/swift-${SV}-release/${UD}/swift-${SV}-RELEASE/swift-${SV}-RELEASE-${UF}.tar.gz"
  mkdir -p /tmp/swift && tar xzf /tmp/swift.tar.gz -C /tmp/swift --strip-components=1
  export PATH=/tmp/swift/usr/bin:$PATH
fi
if command -v swiftc >/dev/null; then
  ok=1
  (cd swift && sh build.sh >/dev/null 2>&1 && cp prism "$W/swift_prism") || { ok=0; echo "swift build failed"; }
  "$W/swift_prism" encode --text "Hello" --size 0 --ecc 1 --out "$W/sw_c.png" --symbols "$W/sw_c.json" || ok=0
  "$W/swift_prism" encode --text "Hello" --size 0 --ecc 1 --mode 1 --out "$W/sw_b.png" --symbols "$W/sw_b.json" || ok=0
  common_check Swift "$W/sw_c.png" "$W/sw_b.png" "$W/sw_c.json" || ok=0
  [ "$("$W/swift_prism" decode "$REF/color.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "swift decode colour failed"; }
  [ "$("$W/swift_prism" decode "$REF/bw.png" 2>/dev/null)" = "Hello" ] || { ok=0; echo "swift decode bw failed"; }
  "$W/swift_prism" decode "$REF/oldfmt.png" >/dev/null 2>&1 && { ok=0; echo "swift accepted old code"; }
  note Swift $([ $ok = 1 ] && echo PASS || echo FAIL)
else
  note Swift "SKIP no toolchain"
fi

echo "=== RESULTS ==="
cat "$RESULTS"
cp "$RESULTS" "$GITHUB_WORKSPACE/out/ports-results.txt" 2>/dev/null || cp "$RESULTS" out/ 2>/dev/null || true
