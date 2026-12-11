# TV Launcher

Özel Android TV ana ekranı: tam ekran fotoğraf, saat/tarih, alt uygulama şeridi.

## Derleme
1. Android Studio ile `TvLauncher` klasörünü açın, Gradle sync bekleyin.
2. Build > Build APK(s) (`app/build/outputs/apk/debug/app-debug.apk`).

## TV'ye kurulum
```
adb connect TV_IP:5555
adb install -r app-debug.apk
```

## Fotoğrafı değiştirme
Dosya ile:
```
adb push foto.jpg /sdcard/Android/data/com.example.tvlauncher/files/wallpaper.jpg
adb shell am broadcast -a com.example.tvlauncher.SET_WALLPAPER
```
URL ile (API/sunucudan çeker, açılışta da yeniler):
```
adb shell am broadcast -a com.example.tvlauncher.SET_WALLPAPER --es url "https://site.com/foto.jpg"
```

## Varsayılan ana ekran yapma
Launcher'ı açın ya da TV'deki Home tuşuna basın, "Her zaman" seçin. Çıkmazsa:
```
adb shell cmd package set-home-activity com.example.tvlauncher/.MainActivity
```
Geri almak için: Ayarlar > Uygulamalar > Varsayılan uygulamalar > Ana ekran, ya da uygulamayı kaldırın.
