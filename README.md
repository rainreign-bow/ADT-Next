# ADT Next 0.6 - plugin Eclipse

## Pasang / update
1. Tutup Eclipse, hapus jar ADT Next lama dari folder `dropins`.
2. Salin `dist\com.adtnext.eclipse_0.6.0.jar` ke `dropins`, jalankan `eclipse.exe -clean`.
3. Window > Preferences > ADT Next: Android SDK, Apache Ant, JDK 17, dan Mode offline.

Belum punya SDK: jalankan `scripts\setup-sdk.bat`.

## SDK Manager
Menu ADT Next > SDK Manager (juga tombol di toolbar).
- "Muat daftar online", centang paket, lalu "Pasang / perbarui" atau "Hapus".
- Lisensi ditampilkan untuk kamu baca dan setujui sendiri.
- Butuh Command-line Tools di `<sdk>\cmdline-tools\latest`. Tanpa itu, hanya daftar terpasang yang tampil.

## Debug lewat Wi-Fi
ADT Next > Perangkat Wi-Fi (atau tombol "Wi-Fi"). HP dan PC di jaringan yang sama.
- Android 11+: aktifkan Debugging nirkabel, klik "Pair dengan QR", pindai dari HP. Cukup sekali.
  Kalau QR tidak terdeteksi (mDNS diblokir), pakai "Pair dengan kode".
- Android 10 ke bawah: colok USB sekali, klik "USB ke Wi-Fi", cabut kabel. Ulangi setelah HP restart.
- Saat Run, HP yang sudah dikenal disambungkan otomatis.
- Butuh platform-tools 30 ke atas. Windows mungkin meminta izin firewall untuk adb.

## File XML baru
Ctrl+Alt+N, atau ADT Next > New Android XML File (juga File > New > Other).
Pilih jenis (layout, values, drawable, menu, anim, color, xml), beri nama, Finish.

## Properties > Android
Klik kanan project > Properties > Android: build target, Minimum SDK, Target SDK, Build-Tools,
Is Library, dan library project. Disimpan ke `project.properties` (`target=android-N`).
"(ikuti manifest)" memakai nilai AndroidManifest.xml. Restore Defaults memuat ulang isi file.

## Project ADT lama
1. File > Import > General > Existing Projects into Workspace.
   Impor juga library project-nya (misalnya `appcompat_v7`).
2. Klik kanan project > ADT Next > Sync (R.java dan Library).
3. Run As > Android Application.

Tidak perlu Convert. File sumber, manifest, dan properties tidak diubah. Yang ditulis:
`gen/` (R.java, BuildConfig.java; juga di library project) dan `build/`.
Penyesuaian hanya pada salinan manifest di `build/adtnext/`: `android:exported` diisi bila kosong,
dan targetSdk dari manifest yang di bawah 24 dinaikkan (kecuali kamu memilih sendiri di Properties).
minSdk di bawah 21 didukung selama total method di bawah 64K.
Setelah mengubah resource di project yang tidak di-convert, jalankan Sync lagi.

## Library
- JAR dan AAR: taruh di `libs\`, lalu Sync.
- Ivy: buat `ivy.xml` di root project, lalu Sync.
  Urutan pencarian: `%USERPROFILE%\.adtnext\repo` (format Maven), Google, Maven Central.
- `ivysettings.xml` milik sendiri di root project dipakai bila ada.
- Offline: sekali Sync saat online, hasilnya tersimpan di `%USERPROFILE%\.adtnext\ivy-cache`.

Contoh `ivy.xml` untuk AppCompat:

    <ivy-module version="2.0">
      <info organisation="app" module="app"/>
      <configurations><conf name="default"/></configurations>
      <dependencies>
        <dependency org="androidx.appcompat" name="appcompat" rev="1.7.0" conf="default->default"/>
        <override org="org.jetbrains.kotlin" rev="1.8.22"/>
      </dependencies>
    </ivy-module>

Catatan: AndroidX tidak bisa dicampur dengan `android.support.*` di satu project.

## Lainnya
- Preview layout: Window > Show View > Other > Other > ADT Next Preview.
  Hanya perkiraan: tema, style, gambar PNG, dan custom view tidak ditiru.
- Logcat: ADT Next > Logcat. Hentikan lewat view Progress.
- Command line: `ant run` di `samples\HelloWorld`.

## Membangun ulang plugin
    ant -f build-plugin.xml -Declipse.home=C:\eclipse -Divy.jar=C:\ivy\ivy-2.5.x.jar

`dist\engine\ivy.jar` adalah Apache Ivy 2.5.0 (Apache License 2.0).

## Belum ada
Build release, debugger, NDK build, data binding, view binding,
annotation processor. Penggabung manifest buatan sendiri, bukan yang resmi.

## Status pengujian
Diuji di Linux dengan android.jar API 23, `dx` sebagai `d8`, adb tiruan, dan library buatan
untuk uji: project ADT lama + library project + JAR, AAR lewat Ivy offline, preview.
Belum diuji: Windows, Eclipse 2024-06, menu dan view di layar, Logcat, unduhan online,
AndroidX/AppCompat asli, appcompat_v7 asli, SDK API 37, d8 asli, dan HP fisik.
SDK Manager hanya diuji dengan `sdkmanager` tiruan, belum dengan Command-line Tools asli.
