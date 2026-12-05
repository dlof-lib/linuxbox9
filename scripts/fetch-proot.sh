#!/usr/bin/env bash
# يجلب proot ومكتباته من مستودع Termux ويضعها داخل jniLibs
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REPO="https://packages.termux.dev/apt/termux-main"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

for pair in aarch64:arm64-v8a arm:armeabi-v7a x86_64:x86_64; do
  arch=${pair%:*}; abi=${pair#*:}
  d="$WORK/$arch"; mkdir -p "$d/root"
  curl -fsSL --retry 3 "$REPO/dists/stable/main/binary-$arch/Packages" -o "$d/Packages"
  for pkg in proot libtalloc libandroid-shmem; do
    info=$(awk -v p="$pkg" 'BEGIN{RS=""; FS="\n"} {n="";f="";s=""; for(i=1;i<=NF;i++){split($i,a,": "); if(a[1]=="Package")n=a[2]; if(a[1]=="Filename")f=a[2]; if(a[1]=="SHA256")s=a[2]} if(n==p){print f, s}}' "$d/Packages")
    read -r file sha <<<"$info"
    curl -fsSL --retry 3 "$REPO/$file" -o "$d/$pkg.deb"
    echo "$sha  $d/$pkg.deb" | sha256sum -c -
    mkdir -p "$d/$pkg"
    (cd "$d/$pkg" && ar x "../$pkg.deb" && tar -xf data.tar.* -C ../root)
  done
  usr="$d/root/data/data/com.termux/files/usr"
  out="$ROOT/app/src/main/jniLibs/$abi"; mkdir -p "$out"
  cp "$usr/bin/proot" "$out/libproot.so"
  cp "$usr/libexec/proot/loader" "$out/libloader.so"
  cp -L "$usr/lib/libtalloc.so.2" "$out/libtalloc.so"
  cp -L "$usr/lib/libandroid-shmem.so" "$out/libandroid-shmem.so"
  ls -l "$out"
done
