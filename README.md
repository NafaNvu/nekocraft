# Neko Craft

Server Minecraft Bedrock (vanilla) yang berjalan di HP Android. Paket: `nafa.nekolabs.mine`.

## Syarat
- Android 8.0+ 64-bit (arm64). Bedrock Vanilla memakai sekitar 1,7 GB RAM (diukur di Linux ARM64), jadi perlu HP 3-4 GB.
- HP 1-2 GB: pakai PocketMine-MP (pemakaian RAM belum diukur).

## Cara pakai
1. Unduh APK dari tab **Actions** > run terbaru > artifact `NekoCraft-apk`.
2. Buka aplikasi, tekan **Pasang** (server diunduh dari Mojang setelah kamu setuju EULA).
3. Tekan **Start**, lalu tambahkan server di Minecraft dengan IP yang tampil, port 19132.

## Cara kerja
Android > proot > glibc mini (dari Ubuntu 24.04) > Box64 > `bedrock_server` (x86_64).
Runtime dibuat oleh `runtime/build.sh` saat CI.

## Catatan
- `app/debug.keystore` hanya kunci debug (password `android`). Jangan dipakai untuk rilis.
- Android 12+ bisa mematikan proses anak; matikan optimasi baterai untuk aplikasi ini.
- Tab: Server (konsol), Dunia (buat/impor/ekspor/hapus), Sistem (hardware, manajer), Atur.
- Alpine sudah dicoba: Box64 gagal dibuild di musl, jadi dipakai rootfs mini glibc.
- Jenis server: Bedrock Vanilla, PocketMine-MP, PowerNukkitX, Paper, Java Vanilla; versi bisa dipilih.
- Tab File: file manager folder server. Java dan PHP diunduh saat dibutuhkan.
- Hanya Bedrock 1.26.71 yang sudah diuji di CI. Versi dan jenis server lain belum diuji.
- Belum ada: tunnel.
