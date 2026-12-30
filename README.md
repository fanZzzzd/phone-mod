# HP Mod (Fabric 1.21.11)

## Build
1. Pasang JDK 21.
2. Buka folder ini di IntelliJ IDEA (Gradle 9.2 atau lebih baru), lalu jalankan task `build`.
   Lewat terminal: `gradle build`
3. Ambil `build/libs/hpmod-1.0.0.jar`.

## Pasang
Jar ini dan Fabric API harus ada di folder `mods` **server dan semua pemain**.

## Kontrol
- `K` buka HP
- `J` jawab, `H` tolak/akhiri, `N` mic mati/aktif, `U` telepon kontak terakhir
- Semua tombol bisa diganti di Options > Controls > Key Binds, atau lewat "Atur Tombol" di HP
- `V` tahan untuk voice chat jarak dekat (48 blok)
- `/pm <nama> <pesan>` dan `/r <pesan>`

- Posisi HP (kiri/tengah/kanan) diatur di beranda HP. Video call selalu tampil di bingkai HP di tengah, kamera menghadap depan lawan bicara.

- Command: `/call <nama>`, `/videocall <nama>`, `/jawab`, `/tolak`, `/tutup`
- Pemain lain melihat tangan kirimu terangkat saat HP dibuka atau saat menelepon (belum ada model HP di tangan).

- Saat HP terbuka kamu tetap bisa jalan dan lompat (kecuali sedang mengetik atau melihat video call).
- Server: taruh jar dan Fabric API di folder `mods` server Fabric 1.21.11. Untuk server Paper: taruh `hpmod-paper-1.0.0.jar` di folder `plugins` (pemain tetap memakai mod Fabric).

## Batasan
- Video call hanya tampil kalau lawan berada dalam jarak render/tracking dan di dimensi yang sama.
- Saat video call terlihat, karaktermu diam. HP menutup otomatis kalau kamu diserang.
- Riwayat chat hanya disimpan selama sesi. Pesan offline disimpan di folder world.
- Audio tidak dienkripsi di luar enkripsi koneksi server, dan belum ada noise suppression.
- macOS: launcher perlu izin mikrofon.
