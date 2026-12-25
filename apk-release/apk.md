# APK · corrida 4 (51849478482) · 8142dec60ce501ba024c12e5a7df4ab8f92559f4 · perfil release
resultado: success / verificación: success
archivo: Absolute-LR-0.9.3-lr.4-arm64-release.apk
firma: clave de prueba (caché del repositorio)
WARNING: A restricted method in java.lang.System has been called
WARNING: java.lang.System::loadLibrary has been called by org.conscrypt.NativeLibraryUtil in an unnamed module (file:/usr/local/lib/android/sdk/build-tools/35.0.0/lib/apksigner.jar)
WARNING: Use --enable-native-access=ALL-UNNAMED to avoid a warning for callers in this module
WARNING: Restricted methods will be blocked in a future release unless native access is enabled

Signer #1 certificate SHA-256 digest: e30cd271b8d7acc6efeba63dd9b0367614ea58ea08d299770556cdf234b27096
package: name='dev.absolutelr.game' versionCode='1004' versionName='0.9.3-lr.4' platformBuildVersionName='16' platformBuildVersionCode='36' compileSdkVersion='36' compileSdkVersionCodename='16'
targetSdkVersion:'35'
application-label:'Absolute LR'
native-code: 'arm64-v8a'
tamaño: 60775229 bytes
sha256: 0b52d94515d61ee82c19a1e0b8a8dc56a752128939f69bd1c888ff58920c72c2
commit dentro del APK: 8142dec60ce501ba024c12e5a7df4ab8f92559f4
sin identificadores de cuenta de otros proyectos
lib/arm64-v8a/libadrenotools.so 55480
lib/arm64-v8a/libc++_shared.so 1794776
lib/arm64-v8a/libfile_redirect_hook.so 5168
lib/arm64-v8a/libhook_impl.so 55512
lib/arm64-v8a/libmain_hook.so 5528
lib/arm64-v8a/libstarling_java.so 7496
lib/arm64-v8a/libstarling_javac.so 7720
lib/arm64-v8a/libsunrise_android.so 122962904
sin archivos de Minecraft

## Errores

## Final del registro
  116 |     };
      |     ^
/home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass/android_linker_ns.cpp:106:5: warning: 'snprintf' will always be truncated; specified size is 3, but format string expands to at least 4 [-Wformat-truncation]
  106 |     snprintf(sonameOverwrite.data(), sonameOverwrite.size(), "%03u", TargetId++);
      |     ^
3 warnings generated.
+ /usr/local/lib/android/sdk/ndk/27.3.13750724/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang -O2 -shared -fPIC -fvisibility=hidden -Wall -Wextra -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/include -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/hook -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass -Wl,-z,max-page-size=16384 -Wl,-z,global -o /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/libmain_hook.so /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/hook/main_hook.c -L/home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android -l:libhook_impl.so -llog
+ /usr/local/lib/android/sdk/ndk/27.3.13750724/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang -O2 -shared -fPIC -fvisibility=hidden -Wall -Wextra -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/include -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/hook -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass -Wl,-z,max-page-size=16384 -Wl,-z,global -o /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/libfile_redirect_hook.so /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/hook/file_redirect_hook.c -L/home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android -l:libhook_impl.so -llog
+ /usr/local/lib/android/sdk/ndk/27.3.13750724/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang++ -O2 -shared -fPIC -std=c++17 -Wall -Wextra -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/include -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/hook -I /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass -Wl,-z,max-page-size=16384 -o /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/libadrenotools.so /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/driver.cpp /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass/android_linker_ns.cpp /home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass/elf_soname_patcher.cpp -llog -landroid -ldl
/home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/driver.cpp:109:5: warning: missing field 'id' initializer [-Wmissing-field-initializers]
  109 |     };
      |     ^
/home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/src/driver.cpp:145:5: warning: missing field 'va_len' initializer [-Wmissing-field-initializers]
  145 |     };
      |     ^
2 warnings generated.
/home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass/android_linker_ns.cpp:68:5: warning: missing field 'reserved_addr' initializer [-Wmissing-field-initializers]
   68 |     };
      |     ^
/home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass/android_linker_ns.cpp:116:5: warning: missing field 'reserved_addr' initializer [-Wmissing-field-initializers]
  116 |     };
      |     ^
/home/runner/work/Absolute-LR-A/Absolute-LR-A/third_party/libadrenotools/lib/linkernsbypass/android_linker_ns.cpp:106:5: warning: 'snprintf' will always be truncated; specified size is 3, but format string expands to at least 4 [-Wformat-truncation]
  106 |     snprintf(sonameOverwrite.data(), sonameOverwrite.size(), "%03u", TargetId++);
      |     ^
3 warnings generated.
+ /usr/local/lib/android/sdk/build-tools/35.0.0/zipalign -P 16 -f 4 /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/unsigned.apk /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/aligned.apk
+ /usr/local/lib/android/sdk/build-tools/35.0.0/apksigner sign --ks /home/runner/.lr-star-key/key.p12 --ks-key-alias lr --ks-pass env:SUNRISE_ANDROID_STORE_PASSWORD --key-pass env:SUNRISE_ANDROID_KEY_PASSWORD --out /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/Absolute-LR-0.9.3-lr.4-arm64-v8a.apk /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/aligned.apk
WARNING: A restricted method in java.lang.System has been called
WARNING: java.lang.System::loadLibrary has been called by org.conscrypt.NativeLibraryUtil in an unnamed module (file:/usr/local/lib/android/sdk/build-tools/35.0.0/lib/apksigner.jar)
WARNING: Use --enable-native-access=ALL-UNNAMED to avoid a warning for callers in this module
WARNING: Restricted methods will be blocked in a future release unless native access is enabled

+ /usr/local/lib/android/sdk/build-tools/35.0.0/apksigner verify /home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/Absolute-LR-0.9.3-lr.4-arm64-v8a.apk
WARNING: A restricted method in java.lang.System has been called
WARNING: java.lang.System::loadLibrary has been called by org.conscrypt.NativeLibraryUtil in an unnamed module (file:/usr/local/lib/android/sdk/build-tools/35.0.0/lib/apksigner.jar)
WARNING: Use --enable-native-access=ALL-UNNAMED to avoid a warning for callers in this module
WARNING: Restricted methods will be blocked in a future release unless native access is enabled

/home/runner/work/Absolute-LR-A/Absolute-LR-A/target/android/Absolute-LR-0.9.3-lr.4-arm64-v8a.apk
