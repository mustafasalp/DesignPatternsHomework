# PuzzleQuest — Tasarım Desenleri Vize Ödevi (2026)

**İzmir Kâtip Çelebi Üniversitesi — Tasarım Desenleri (2026) Vize Ödevi (Bireysel Proje)**

`PuzzleQuest`, tamamen **çevrimdışı** çalışan, hikâye karmaşasından arındırılmış, 5 istasyonlu bir **bulmaca keşif oyunudur**. Projenin temel odağı; **6 GoF tasarım deseni**, **Repository deseni**, **MVVM mimarisi**, **SOLID prensipleri** ve kolay anlatılabilir/genişletilebilir temiz Kotlin kod yapısıdır.

---

## Teknoloji Yığını ve Sürümler

| Bileşen | Seçim / Sürüm |
| :--- | :--- |
| **Dil** | Kotlin (Android Studio AGP `9.0.1` yerleşik Kotlin desteği) |
| **Platform** | Native Android (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`) |
| **JDK (Derleme)** | OpenJDK `21.0.10` (Android Studio gömülü `jbr`) |
| **Gradle** | `9.3.1` (Wrapper dahil) |
| **UI & Mimari** | Jetpack Compose (BOM `2025.05.00`), Material 3, Navigation Compose `2.9.0`, **MVVM** (`ViewModel` + `StateFlow`) |
| **Kalıcı Veri** | Saf Android **`SQLiteOpenHelper`** (**Repository** deseni arkasında) |
| **QR Tarama** | CameraX `1.4.2` + Google ML Kit Barcode Scanning `17.3.0` (`FORMAT_QR_CODE`) |
| **Test** | JUnit `4.13.2` (JVM domain/data/ViewModel testleri) + AndroidX Test (`SqlitePersistenceTest`) |
| **Desteklenen Ortam** | Fiziksel Android cihaz (API 26+) veya Android Studio Emulator (`Pixel_7` / `Pixel_9`) |

---

## Uygulanan Tasarım Desenleri (6 GoF + Repository + MVVM)

| # | Desen | Kategori | Ana Sınıf / Arayüzler | Çözdüğü Problem |
| :-: | :--- | :--- | :--- | :--- |
| 1 | **Builder** | Creational (GoF) | `ScenarioBuilder`, `TaskGroupBuilder` | Senaryo kurulumu + yinelenen ID, eksik önkoşul ve döngüsel bağımlılık (DFS) doğrulaması |
| 2 | **Composite** | Structural (GoF) | `TaskComponent`, `TaskLeaf`, `TaskGroup` | Tekil görev ve iç içe görev gruplarının ilerleme hesabını ortak arayüzle yönetme |
| 3 | **Adapter** | Structural (GoF — Ek) | `StationCodeSource`, `QrScannerCodeAdapter`, `ManualEntryCodeAdapter` | ML Kit QR tarama ve elle kod girişini aynı doğrulama/etkinleştirme akışına uyarlama |
| 4 | **State** | Behavioral (GoF) | `TaskState`, `LockedState`, `ReadyState`, `InProgressState`, `CompletedState` | Durum bazlı oyun kurallarını domain katmanında kapsülleme |
| 5 | **Observer** | Behavioral (GoF) | `GameEvent`, `GameEventListener`, `GameEventPublisher` | Yalnızca başarılı kalıcı kayıttan sonra UI/bildirim abonelerini güncelleme |
| 6 | **Strategy** | Behavioral (GoF — Ek) | `AnswerValidationStrategy`, `AnswerValidatorRegistry`, `ScoringStrategy`, `StandardScoringStrategy` | Cevap doğrulama ve puanlama politikalarını oyun akışından ayırma |
| 7 | **Repository** | Veri Erişimi (Zorunlu) | `GameRepository`, `SqliteGameRepository`, `InMemoryGameRepository` | SQLite erişimini ve atomik transaction'ları soyutlama |
| 8 | **MVVM** | Mimari (Zorunlu) | `GameViewModel`, `GameUiState`, Compose Ekranları | Sunum katmanını domain kurallarından ayırma |

> Detaylı UML Sınıf, State ve Sequence diyagramları ile genişletilebilirlik açıklamaları için [docs/DESIGN_DOCUMENT.md](docs/DESIGN_DOCUMENT.md) dosyasına bakın.

---

## Kurulum ve Çalıştırma

### 1. Gereksinimler
- Android Studio (gömülü **OpenJDK 21**) veya JDK 21 kurulumu
- Android SDK Platform `35` ve Build-Tools `35.0.0+`

### 2. `local.properties` Ayarı
Proje kökünde `local.properties` dosyası oluşturup kendi SDK yolunuzu yazın:
```properties
sdk.dir=C\:\\Users\\<KULLANICI>\\AppData\\Local\\Android\\Sdk
```

### 3. Derleme ve Test Komutları (Windows PowerShell)
Sistem `PATH` üzerinde farklı bir JDK (ör. JDK 24) varsa Gradle komutlarını Android Studio JBR **JDK 21** ile çalıştırın:

```powershell
# Birim testlerini çalıştır ve debug APK üret
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest assembleDebug

# Android enstrümante test APK'sını derle (emülatör gerekmez)
.\gradlew.bat assembleDebugAndroidTest

# Bağlı cihaz/emülatörde SQLite kalıcılık testini çalıştır (Kabul Kontrolü #5)
.\gradlew.bat connectedDebugAndroidTest
```

Derleme çıktısı: `app/build/outputs/apk/debug/app-debug.apk`

---

## QR Kütüphanesi Entegrasyonu ve Elle Giriş Desteği

- **Kamera & Kod Çözme:** `ScannerScreen.kt` içinde CameraX (`Preview`, `ImageAnalysis`) ve Google ML Kit `BarcodeScanning.getClient(FORMAT_QR_CODE)` kullanılır.
- **Adapter Entegrasyonu:** ML Kit'ten dönen `Barcode` nesnesi `QrScannerCodeAdapter(barcode)` ile `StationCodeSource` arayüzüne uyarlanır.
- **Elle Giriş ve Fallback:** Kamera donanımı yoksa, kamera izni reddedilirse veya başlatma hatası olursa kullanıcıya açıklayıcı durum kartı gösterilir ve alttaki **Elle İstasyon Kodu Girişi** (`ManualEntryCodeAdapter`) aynı `GameEngine.activateStation(...)` akışını çalıştırır.
- **Güvenlik Kuralı:** QR kod biçimi `PUZZLE:<SENARYO>:<GÖREV>` şeklindedir ve doğru cevabı asla içermez.

---

## Cevap Doğrulama ve Puanlama Politikaları

- **Boşluk Politikası:** Tüm cevap türlerinde baş/son boşluklar (`trim()`) yok sayılır.
- **Çoktan Seçmeli (`MultipleChoiceValidationStrategy`):** Seçenek anahtarı (`A`/`B`/`C`/`D`) büyük/küçük harf duyarsız karşılaştırılır.
- **Sayısal (`NumericValidationStrategy`):** Hem `.` hem `,` ondalık ayırıcı kabul edilir; mutlak tolerans **±0.001**.
- **Kısa Metin / Şifre (`ShortTextValidationStrategy`):** Büyük/küçük harf duyarsız (`Locale.ROOT`), ardışık iç boşluklar tek boşluğa indirgenir.
- **Puanlama (`StandardScoringStrategy`):**
  - `GörevPuanı = max(0, 100 - 10 * H - 5 * W)`
  - `H`: İlk kez açılan farklı ipucu sayısı (tekrar açma ek ceza getirmez).
  - `W`: Tamamlama öncesi yanlış cevap sayısı (geçersiz QR kodları `W`'yi artırmaz).
  - Maksimum senaryo puanı: **`500`** (`5 × 100`).

---

## Proje Klasör Yapısı

```text
app/src/main/java/com/puzzlequest/
├── domain/                 # %100 Saf Kotlin (0 Android importu)
│   ├── adapter/            # GoF Adapter (StationCodeSource, ManualEntryCodeAdapter)
│   ├── builder/            # GoF Builder (ScenarioBuilder + DFS cycle validation)
│   ├── composite/          # GoF Composite (TaskComponent, TaskLeaf, TaskGroup)
│   ├── engine/             # GameEngine (tüm desenleri orkestre eder)
│   ├── model/              # Değişmez domain modelleri
│   ├── observer/           # GoF Observer (GameEvent, Publisher, Listener)
│   ├── repository/         # GameRepository arayüzü (DIP)
│   ├── seed/               # DefaultScenarioFactory (Senaryo S1)
│   ├── state/              # GoF State (Locked, Ready, InProgress, Completed)
│   └── strategy/           # GoF Strategy (AnswerValidation & Scoring)
├── data/
│   ├── scanner/            # QrScannerCodeAdapter (ML Kit Barcode -> StationCodeSource)
│   └── sqlite/             # PuzzleDbHelper, SqliteGameRepository
└── ui/
    ├── navigation/         # PuzzleQuestApp (Scaffold, NavigationBar, NavHost)
    ├── screens/            # 6 Compose ekranı
    ├── state/              # GameUiState, FeedbackBanner
    ├── theme/              # Material 3 tema
    └── viewmodel/          # GameViewModel (Observer) + Factory

docs/
├── ANSWER_KEY.md           # Öğretim elemanı cevap anahtarı ve kabul kontrolü raporu
├── DESIGN_DOCUMENT.md      # PDF'e dönüştürmeye hazır tasarım dokümanı + UML diyagramları
└── qr_cards/               # 5 okunabilir QR PNG + yazdırılabilir qr_cards.html
```

---

## Teslim Materyalleri ve Kabul Kontrolleri

- **QR İstasyon Kartları:** `docs/qr_cards/T1_PUZZLE_S1_T1.png` .. `T5_PUZZLE_S1_T5.png` ve `docs/qr_cards/qr_cards.html`
- **Cevap Anahtarı & Kabul Kontrolü Raporu:** [docs/ANSWER_KEY.md](docs/ANSWER_KEY.md)
- **Tasarım Dokümanı (UML'li):** [docs/DESIGN_DOCUMENT.md](docs/DESIGN_DOCUMENT.md)
- **JVM Birim Testleri:** **27/27 başarılı** (Kabul Kontrolleri #1, #2, #3, #4, #6 + Adapter/Composite/Observer/MVVM)
- **Android Kalıcılık Testi:** `SqlitePersistenceTest` derlendi (`app-debug-androidTest.apk` hazır; **Kabul Kontrolü #5**).

---

## Yapay Zekâ Kullanım Beyanı

Bu proje geliştirilirken tasarım planlaması, Kotlin/Jetpack Compose kod iskeletlerinin oluşturulması, ISO/IEC 18004 QR kart üretim betiği ve test senaryolarının yazılmasında yapay zekâ asistanından yararlanılmıştır. Tüm tasarım desenleri, SOLID prensipleri, SQLite transaction kuralları ve birim testleri proje sahibi tarafından gözden geçirilmiş, doğrulanmış ve sözlü değerlendirmede açıklanabilecek/genişletilebilecek sade bir yapıda tutulmuştur.

## Kaynaklar

1. Freeman, E., Robson, E., Bates, B., & Sierra, K. *Head First Design Patterns*, O'Reilly, 2004.
2. Gamma, E., Helm, R., Johnson, R., & Vlissides, J. *Design Patterns: Elements of Reusable Object-Oriented Software*, 1995.
3. Nystrom, R. *Game Programming Patterns*, 2014.
4. Refactoring.Guru — https://refactoring.guru/
5. SourceMaking — https://sourcemaking.com/design_patterns
6. Android Developers — Jetpack Compose, CameraX & ML Kit Barcode Scanning Documentation.
