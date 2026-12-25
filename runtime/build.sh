#!/usr/bin/env bash
# Membuat rootfs.bin (glibc mini arm64 + Box64) dan proot.bin di app/src/main/assets.
set -euo pipefail
cd "$(dirname "$0")"
BOX64_TAG=v0.4.4
ASSETS=../app/src/main/assets
mkdir -p "$ASSETS" work
ASSETS=$(cd "$ASSETS" && pwd)

git clone --depth 1 --branch "$BOX64_TAG" https://github.com/ptitSeb/box64 work/box64
cmake -S work/box64 -B work/box64/build -DARM64=1 -DBAD_SIGNAL=ON -DCMAKE_BUILD_TYPE=RelWithDebInfo \
  -DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=aarch64 \
  -DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc -DCMAKE_ASM_COMPILER=aarch64-linux-gnu-gcc \
  -DCMAKE_INSTALL_PREFIX=/usr/local
cmake --build work/box64/build -j"$(nproc)"
DESTDIR="$PWD/work/destdir" cmake --install work/box64/build

# Susun ulang: di Ubuntu /bin dan /lib adalah symlink ke /usr.
rm -rf box64-install
mkdir -p box64-install/usr/local/bin box64-install/usr/lib/box64-x86_64-linux-gnu box64-install/etc
cp work/box64/build/box64 box64-install/usr/local/bin/
aarch64-linux-gnu-strip box64-install/usr/local/bin/box64
cp work/box64/x64lib/* box64-install/usr/lib/box64-x86_64-linux-gnu/
cp work/box64/system/box64.box64rc box64-install/etc/

docker build --platform linux/arm64 -t nekocraft-rootfs .
# Pastikan Box64 bisa jalan di dalam rootfs.
docker run --rm --platform linux/arm64 nekocraft-rootfs /usr/local/bin/box64 --version
id=$(docker create --platform linux/arm64 nekocraft-rootfs /usr/local/bin/box64)
rm -rf work/rootfs && mkdir work/rootfs
docker export "$id" | sudo tar -x -C work/rootfs
docker rm "$id"
# Penyimpanan aplikasi Android tidak mendukung hardlink.
sudo tar -C work/rootfs --hard-dereference --exclude=./dev --exclude=./.dockerenv -czf "$ASSETS/rootfs.bin" .
sudo chown "$(id -u):$(id -g)" "$ASSETS/rootfs.bin"
# File milik root membuat langkah Gradle di CI gagal memindai workspace.
sudo rm -rf work/rootfs

# proot untuk Android (bionic) dari repo paket Termux, diverifikasi dengan SHA256 indeksnya.
REPO=https://packages.termux.dev/apt/termux-main
curl -fsSL "$REPO/dists/stable/main/binary-aarch64/Packages" -o work/Packages
for pkg in proot libtalloc libandroid-shmem; do
  read -r file sum < <(awk -v p="$pkg" '
    /^Package: /{on=($2==p)} on&&/^Filename: /{f=$2} on&&/^SHA256: /{s=$2}
    /^$/{if(on){print f,s; exit}}' work/Packages)
  curl -fsSL "$REPO/$file" -o "work/$pkg.deb"
  echo "$sum  work/$pkg.deb" | sha256sum -c -
  dpkg-deb -x "work/$pkg.deb" work/termux
done
U=work/termux/data/data/com.termux/files/usr
rm -rf work/proot && mkdir work/proot
cp "$U/bin/proot" "$U/libexec/proot/loader" work/proot/
cp -L "$U/lib/libtalloc.so.2" work/proot/
[ -e "$U/lib/libandroid-shmem.so" ] && cp -L "$U/lib/libandroid-shmem.so" work/proot/
# Gagalkan build bila ada library proot yang bukan bawaan Android dan belum ikut dikemas.
for lib in $(readelf -d work/proot/proot work/proot/libtalloc.so.2 | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p' | sort -u); do
  echo "proot butuh: $lib"
  case $lib in libc.so|libm.so|libdl.so|liblog.so) ;; *) test -e "work/proot/$lib" ;; esac
done
chmod 755 work/proot/*
tar -C work/proot -czf "$ASSETS/proot.bin" .
ls -lh "$ASSETS"
