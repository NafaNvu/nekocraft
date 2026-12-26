# Rootfs mini: hanya loader glibc, library yang dipakai Box64/BDS, sertifikat, dan Box64.
# OpenSSL x86_64 asli untuk PHP PocketMine: wrapper bawaan Box64 tidak lengkap. Hanya disalin, tidak dijalankan.
FROM --platform=linux/amd64 ubuntu:24.04 AS x86

FROM ubuntu:24.04 AS build
COPY --from=x86 /usr/lib/x86_64-linux-gnu/libssl.so.3 /usr/lib/x86_64-linux-gnu/libcrypto.so.3 /usr/lib/box64-x86_64-linux-gnu/
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates libcurl4
COPY box64-install/ /
RUN set -eu; L=/usr/lib/aarch64-linux-gnu; mkdir -p /out; \
  keep() { for f in "$@"; do cp --parents -L "$f" /out; done; }; \
  for f in /usr/local/bin/box64 /usr/bin/env $L/libcurl.so.4 $L/libstdc++.so.6 $L/libgcc_s.so.1 \
      $L/libc.so.6 $L/libm.so.6 $L/libdl.so.2 $L/libpthread.so.0 $L/librt.so.1 $L/libresolv.so.2 \
      $L/libutil.so.1 $L/libz.so.1 $L/libssl.so.3 $L/libcrypto.so.3; do \
    keep "$f"; \
    for dep in $(ldd "$f" | grep -o '/[^ )]*' | grep -v ':$'); do keep "$(echo "$dep" | sed 's|^/lib/|/usr/lib/|')"; done; \
  done; \
  keep $L/ld-linux-aarch64.so.1 /etc/ssl/certs/ca-certificates.crt /etc/box64.box64rc /etc/nsswitch.conf; \
  cp -a --parents /usr/lib/box64-x86_64-linux-gnu /etc/ssl/certs /usr/share/ca-certificates /out; \
  mkdir -p /out/etc /out/root /out/tmp /out/proc /out/sys /out/dev; \
  ln -s usr/lib /out/lib; ln -s usr/bin /out/bin; ln -sf aarch64-linux-gnu/ld-linux-aarch64.so.1 /out/usr/lib/ld-linux-aarch64.so.1

FROM scratch
COPY --from=build /out/ /
