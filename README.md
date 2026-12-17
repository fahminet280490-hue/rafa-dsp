Anda dapat mengekspor proyek ini melaluimenu Pengaturandi AI Studio untuk mengunduh proyek sebagaiZIP, mendorongnya keGitHub, atau langsung membuatAPK/AABdari dalam AI Studio.
Jika Anda mengekspor ZIP untuk mem-build APK sendiri secara lokal:
Ekstrak ZIP lalu buka proyek diAndroid Studio(atau gunakan terminal dengan JDK 11+ dan Android SDK terpasang).
Untuk build debug, pastikan file debug.keystore tersedia di root proyek (jika belum ada di dalam ZIP, buat dengan keytool menggunakan alias androiddebugkey dan password android ), lalu jalankan ./gradlew assembleDebug (atau pilihBuat > Buat Bundel/APK > Buat APKdi Android Studio).
Untuk rilis build, siapkan keystore Anda sendiri dan atur variabel lingkungan KEYSTORE_PATH , STORE_PASSWORD , dan KEY_PASSWORD sebelum menjalankan ./gradlew assembleRelease .
