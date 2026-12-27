# Orbital Catch 1.5.0

[English](README.md) · [Katkı rehberi](CONTRIBUTING.md) · [Üçüncü taraf bildirimleri](THIRD_PARTY_NOTICES.md)

Roketi kule kollarının arasına getir, piste indir veya dalgalarla hareket eden gemiyi yakala. Gemide irtifayla birlikte güverteye göre düşüş hızını izle. Android sürümü Türkçe, İngilizce ve Brezilya Portekizcesini destekler.

## Android önizlemesini derleme

JDK 17, Android SDK Platform 37.0, NDK 27.3.13750724 ve CMake 3.22.1 kullan. `ANDROID_HOME` değişkeni Android SDK klasörünü göstermeli. İlk derlemede Gradle ve bağımlılıkları için internet gerekebilir.

Projenin ana klasöründe şu komutları çalıştır.

```sh
cd android
./gradlew -I preview.gradle :app:assembleDebug
```

Derleme sonucunda `android/app/build/outputs/apk/debug/app-debug.apk` oluşur. Önizleme Android 7.0 ve üzeri cihazlarda yayın sürümüyle yan yana çalışır. Kendi geliştirme anahtarınla imzalanır. Başka bilgisayarda oluşturulan önizlemeyi güncelleyemeyebilirsin. Kurulu uygulamayı silmek yerel kayıtları kaldırabilir.

İmzasız bir AAB oluşturmak için `android/keystore.properties` olmadan `android` dizininde `./gradlew :app:bundleRelease` çalıştır. Kendi dağıtımın için sana ait uygulama kimliğini ve imzalama anahtarını kullan. Asıl yayıncıya ait özel anahtarlar depoda yer almaz. Asıl yayının sertifikasını arayan `verifiedRelease` görevi geliştirme için gerekli değildir.

## macOS

Xcode komut satırı araçlarını kur. Projenin ana klasöründe `make run` çalıştır. Ok tuşlarıyla görev seç, **Enter** ile uç veya **P** ile otomatik pilotu izle. İlk eğitim için ana menüde **T** tuşuna bas.

## İlk denemeler

1. İlk görevde OYNA düğmesinden rehberli dersi seçin. + düğmesine iki kez dokunarak gazı %35’e getirin.
2. Uçuş Okulu’nda dördüncü derste İTKİ’yi deneyin. Beşinci derste zaman durmaz. Eğitmen gazı ve yönü yönetirken İTKİ işaretine göre basıp bırakın. Kumandalara dokunarak kontrolü devralabilirsiniz.
3. İniş raporundan Tekrarı İzle’yi seçin. İtki kullandıysanız Son İtki düğmesiyle bırakma anına dönün. Kuleyi kaçırırsanız Kule Geçişi ile en yakın geçişi inceleyin.
4. Pist ve güverte provaları 150 metreden başlar. Gazı üç dokunuşla %32’ye ayarlayın. AYAK ile iniş ayaklarını açın. Gemiye yaklaşırken ok, güverteye göre yatay hareketi gösterir.
5. Serbest Uçuş’ta İniş Gemisi’ni seçip 150 m irtifada önce sıfır, sonra 3 m dalgayla deneyin. Ayarlar cihazda saklanır. Sıfırla ile varsayılanlara dönün ve Ayarları Uygula’ya dokunun. Bu mod XP, madalya ve rekor vermez. Bazı koşullarda otomatik pilot da iniş yapamayabilir.
6. Son Ateşleme’de ilk çalıştırmadan sonra motoru kesmeyin ve gazı %2’nin altına düşürmeyin. Serbest Uçuş’taki tek ateşleme seçeneğiyle farklı rüzgârlarda çalışabilirsiniz.
7. Uçuş Serisi’nde manuel olarak 16 saniye içinde yakalama, pist merkezine 5 metreden yakın iniş ve güverteye göre en fazla 4,5 m/s ile iniş hedeflerini sırayla tamamlayın. Başpilot rütbesi için 250 XP ile 12 madalya gerekir. Bu rütbe Corona boyasını ve Görev 01’de 1× hızda 750 puan hedefini açar.
8. Görevler bölümünde günlük davet koduna Sabit 1× kuralını ekleyebilirsiniz. OC-140 kodları puansız arşiv uçuşu açar. Kodlar puanı çevrimiçi doğrulamaz. Yeni puanlar eski rekorlarla karşılaştırılmaz. Örnek uçuşu görmek için duraklatma ekranından izi açın.

## Testler

Proje ana klasöründen çalıştırın.

```sh
make test
bash tests/test_career.sh
bash tests/test_ghost.sh
```

macOS üzerinde ek arayüz ve yerel kayıt kontrolleri için make test-mac kullanılabilir. Yeni menüler Android sürümündedir.

## Lisans

Özgün kod, belgeler ve hakları katkıda bulunanlara ait olan görseller [MIT lisansıyla](LICENSE) sunulur. Harici bileşenlerin koşullarını [üçüncü taraf bildirimlerinde](THIRD_PARTY_NOTICES.md) bulabilirsin.

## İmza ve gizlilik

[Yayın imzası](docs/signing.md) ve [gizlilik politikası](docs/signing.md#privacy-policy) oyun kayıtlarını, yedeklemeyi ve paylaşımı açıklar.
