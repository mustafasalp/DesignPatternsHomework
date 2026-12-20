# Implementation Plan — PuzzleQuest (Tasarım Desenleri Vize Ödevi)

## Hedef ve Özet

Bu proje, **Tasarım Desenleri (2026) Vize Ödevi** gereksinimlerini karşılayan, çevrimdışı çalışabilen, temiz ve hikâye karmaşasından arındırılmış bir **5 istasyonlu Bulmaca Oyunu (`PuzzleQuest`)** mobil uygulamasıdır.

Temel tasarım öncelikleri:
- **Sadece anlaşılır, ders kitabı netliğinde Design Pattern uygulamaları** (kütüphane içi desenler sayılmaz; her desen kendi açık arayüz ve sınıflarıyla yazılır).
- **%100 SOLID prensipleri uyumu** (özellikle SRP, OCP, LSP, ISP ve DIP).
- **Sözlü değerlendirmede kolay anlatılabilirlik** (*"Yeni görev türü, yeni giriş yöntemi veya yeni puanlama kuralı nasıl eklenir?"* sorularına tek sınıflık doğrudan cevaplar).
- **Bireysel proje kapsamı + Ek Puan hedefleri:**
  - Zorunlu 4 GoF (**Builder, Composite, State, Observer**) + 2 Ek GoF (**Adapter, Strategy**) = **6 GoF Deseni**
  - Zorunlu 2 Mimari/Veri Deseni (**Repository** + **MVVM**)
  - Kamera yok / izin yok / hata / yükleme durumlarını açıkça yöneten **özenli Jetpack Compose Material 3 UI/UX**

---

## Sistem Kontrolü ve Teknoloji Yığını (Tech Stack)

### Sistem Kontrolü Bulguları
| Bileşen | Durum | Konum / Sürüm |
| :--- | :--- | :--- |
| **Android Studio** | Kurulu | `C:\Program Files\Android\Android Studio` |
| **Android Studio JBR (JDK)** | Kurulu | OpenJDK `21.0.10` (`C:\Program Files\Android\Android Studio\jbr`) |
| **Sistem JDK** | Kurulu | Oracle JDK `24.0.2` (`C:\Program Files\Java\jdk-24`) |
| **Android SDK** | Kurulu | `C:\Users\MUSTAFA\AppData\Local\Android\Sdk` (`android-33`, `35`, `36`, `36.1`) |
| **Build Tools** | Kurulu | `35.0.0`, `36.0.0`, `36.1.0`, `37.0.0` |
| **Emülatörler (AVD)** | Hazır | `Pixel_7.avd`, `CENG301_Pixel9` |
| **Gradle / AGP Önbelleği** | Hazır | Gradle `9.3.1`, AGP `9.0.1` / `9.1.0`, Kotlin `2.2.21` / `2.3.0`, Compose BOM `2025.05.00` |

> [!IMPORTANT]
> Sistem ortam değişkenlerinde `JAVA_HOME` ve `ANDROID_HOME` tanımlı değil ve `PATH` üzerindeki `java` JDK 24'ü gösteriyor. Gradle derlemelerinde uyumluluk sorunu yaşamamak için:
> - Proje kökünde `local.properties` içine `sdk.dir=C:\\Users\\MUSTAFA\\AppData\\Local\\Android\\Sdk` yazılacak.
> - Gradle komutları Android Studio'nun gömülü **JDK 21 (`jbr`)** sürümüyle çalıştırılacak.

### Seçilen Tech Stack
- **Dil:** Kotlin (saf Kotlin `domain` paketi — Android bağımlılığı yok, JVM üzerinde milisaniyeler içinde test edilebilir).
- **Platform:** Native Android (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`).
- **UI & Mimari:** Jetpack Compose (Material 3) + **MVVM** (`ViewModel` + `StateFlow`).
- **Veritabanı:** Saf Android **`SQLiteOpenHelper`** (KSP/annotation-processor riski yok; **Repository** deseninin SQL ve transaction akışı tamamen şeffaf ve sunumda anlatması son derece kolay).
- **QR Tarama:** CameraX + Google ML Kit Barcode Scanning (`com.google.mlkit:barcode-scanning`, çevrimdışı/bundled model) + **Adapter** deseni ile aynı akışı kullanan **Elle İstasyon Kodu Girişi** (emülatör ve kamerasız ortamlar için garantili çalışma).
- **QR Kart Üretimi (Teslim Materyali):** ZXing Core veya Python/Kotlin betiği ile 5 adet okunabilir PNG/HTML QR istasyon kartı.
- **Test:** JUnit 4 (6 zorunlu kabul kontrolü + desen birim testleri) ve Android enstrümante/kalıcılık testi.

---

## Mimari ve Tasarım Desenleri Planı

### Genel Mimari (Katmanlı Clean + MVVM)

```mermaid
flowchart TB
    subgraph UI["Sunum Katmanı (MVVM - Jetpack Compose)"]
        Screens["Compose Ekranları (6 Ekran)"]
        VM["GameViewModel (StateFlow + GameEventListener)"]
        Screens -->|"Kullanıcı Eylemleri"| VM
        VM -->|"GameUiState"| Screens
    end

    subgraph Domain["Domain Katmanı (Saf Kotlin - Android Bağımsız)"]
        Engine["GameEngine"]
        Builder["ScenarioBuilder (Builder)"]
        Composite["TaskComponent / TaskGroup / TaskLeaf (Composite)"]
        State["TaskState: Locked / Ready / InProgress / Completed (State)"]
        Strategy["AnswerValidationStrategy & ScoringStrategy (Strategy)"]
        Observer["GameEventPublisher & GameEventListener (Observer)"]
        AdapterIf["StationCodeSource (Adapter Target)"]
        RepoIf["GameRepository (Repository Interface)"]

        Engine --> Builder
        Engine --> Composite
        Engine --> State
        Engine --> Strategy
        Engine --> Observer
        Engine --> AdapterIf
        Engine --> RepoIf
    end

    subgraph Data["Veri & Platform Katmanı"]
        SqliteRepo["SqliteGameRepository + PuzzleDbHelper (SQLiteOpenHelper)"]
        QrAdapter["QrScannerCodeAdapter (CameraX + ML Kit)"]
        ManualAdapter["ManualEntryCodeAdapter (Elle Giriş)"]

        SqliteRepo -.->|"implements"| RepoIf
        QrAdapter -.->|"implements"| AdapterIf
        ManualAdapter -.->|"implements"| AdapterIf
    end

    VM --> Engine
    Observer -.->|"Kayıt sonrası olay yayını"| VM
```

### Tasarım Desenleri Özeti & SOLID Eşleştirmesi

| # | Desen | Kategori | Sorumluluk & Çözdüğü Problem | SOLID Prensipleri |
| :-: | :--- | :--- | :--- | :--- |
| 1 | **Builder** | Creational (GoF) | `ScenarioBuilder`: Senaryo, gruplar ve görevleri adım adım kurar; `build()` aşamasında **yinelenen ID**, **bilinmeyen önkoşul** ve **döngüsel önkoşul (DFS)** hatalarını reddeder. | **SRP** (inşa + doğrulama mantığı modelden ayrılır) |
| 2 | **Composite** | Structural (GoF) | `TaskComponent`, `TaskLeaf`, `TaskGroup`: Tekil görevleri ve grupları ortak arayüzle yönetir; grup tamamlanma oranı özyinelemeli hesaplanır. Grup hiyerarşisi önkoşul DAG'ından tamamen ayrıdır. | **OCP**, **LSP** (yaprak ve grup aynı arayüzden kullanılır) |
| 3 | **Adapter** | Structural (GoF — Ek) | `StationCodeSource`, `QrScannerCodeAdapter`, `ManualEntryCodeAdapter`: Kamera QR çıktısı ve elle kod girişini ortak bir istasyon kodu sözleşmesine uyarlar; `GameEngine` kaynağa bağımlı olmaz. | **DIP**, **OCP** (yeni giriş yöntemi: örn. NFC Adapter eklemek için mevcut kod değişmez) |
| 4 | **State** | Behavioral (GoF) | `TaskState` (`LockedState`, `ReadyState`, `InProgressState`, `CompletedState`): Her durumun izin verdiği/reddettiği davranışları kapsüller; `when/if` karmaşasını önler ve kuralları domain'de zorunlu kılar. | **SRP**, **OCP** (her durumun kuralı kendi sınıfında) |
| 5 | **Observer** | Behavioral (GoF) | `GameEventPublisher`, `GameEventListener`, `GameEvent`: Yalnızca **başarılı veritabanı kaydından sonra** olay yayınlar. UI yenileme, İpucu Günlüğü ve bildirim aboneleri dinler; hiçbiri bağımsız puan vermez. | **OCP**, **DIP** (yeni dinleyici eklemek `GameEngine`'i değiştirmez) |
| 6 | **Strategy** | Behavioral (GoF — Ek) | `AnswerValidationStrategy` (`MultipleChoice`, `Numeric`, `ShortText`) ve `ScoringStrategy` (`StandardScoringStrategy`): Cevap doğrulama ve puanlama politikalarını görev akışından ayırır. | **OCP**, **SRP**, **DIP** (yeni cevap türü veya puan kuralı tek sınıfla eklenir) |
| 7 | **Repository** | Veri Erişimi (Zorunlu) | `GameRepository` (domain arayüzü) + `SqliteGameRepository` + `InMemoryGameRepository`: SQLite erişimini ve atomik transaction'ları soyutlar. | **DIP**, **ISP** |
| 8 | **MVVM** | Mimari (Zorunlu) | `GameViewModel` + `GameUiState` + Compose `Screen` bileşenleri: UI durumunu domain mantığından ayırır. | **SRP**, **DIP** |

### Görev Durum Geçişleri (State Diyagramı)

```mermaid
stateDiagram-v2
    [*] --> Locked : Önkoşullar eksik
    [*] --> Ready : Önkoşul yok (T1)
    Locked --> Ready : Tüm önkoşul görevleri tamamlandı
    Locked --> Locked : Tarama / Cevap / İpucu -> REDDET (eksik önkoşulları göster)
    Ready --> InProgress : Geçerli istasyon kodu (QR veya Elle)
    Ready --> Ready : Cevap / İpucu -> REDDET (önce görev başlatılmalı)
    InProgress --> InProgress : Yanlış cevap (W + 1) / İpucu isteği (ilk kez ise H + 1) / Tekrar tarama (ilerlemeyi koru)
    InProgress --> Completed : Doğru cevap -> Atomik SQLite kayıt -> Puan & İpucu Parçası -> Observer yayını
    Completed --> Completed : Tekrar tarama / Cevap -> Sonucu göster, EK PUAN VERME
```

---

## Oyun İçeriği: 5 İstasyonlu Bulmaca Senaryosu (`S1`)

Ağır hikâye olmadan, tüm ödev mekaniklerini (paralel `T2`/`T3`, birleştirme `T4`, 3 cevap türü, 2 görev grubu, 2'şer ipucu, ipucu günlüğü aktarımı) temiz şekilde gösteren senaryo:

### Görev Grupları (Composite) ve Önkoşul Grafiği (DAG)
- **Grup `G1` — Keşif Bölümü:** `[T1, T2, T3]` *(Grup üyeliği örtük bağımlılık oluşturmaz; `T2` ve `T3` birbirinden bağımsızdır.)*
- **Grup `G2` — Final Bölümü:** `[T4, T5]`

```mermaid
flowchart LR
    T1["T1: Örüntü (Çoktan Seçmeli)"] --> T2["T2: Akrostiş (Kısa Metin)"]
    T1 --> T3["T3: Denklem (Sayısal)"]
    T2 --> T4["T4: Birleştirme (Sayısal)"]
    T3 --> T4
    T4 --> T5["T5: Şifre Çözme (Kısa Metin)"]
```

### Görev, Cevap, İpucu ve QR Tablosu

| Görev | QR İstasyon Kodu | Önkoşul | Cevap Türü | Bulmaca | Doğru Cevap | 2 İpucu | Günlüğe Eklenen Parça |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **T1** | `PUZZLE:S1:T1` | Yok | Çoktan Seçmeli | `2, 6, 12, 20, 30, ?` dizisinde sonraki sayı hangisidir? (`A) 38`, `B) 40`, `C) 42`, `D) 44`) | `C` (`42`) | 1) Farklara bak: `+4, +6, +8, +10...` — 2) Sıradaki artış `+12`: `30 + 12` | *"T2 ve T3 açıldı. İkisinden alacağın kod parçalarını T4'te birleştireceksin."* |
| **T2** | `PUZZLE:S1:T2` | `T1` | Kısa Metin | Her kelimenin baş harfini birleştir: **A**lfa, **L**ogik, **F**ark, **A**dım | `ALFA` | 1) Sadece ilk harfleri yan yana yaz. — 2) 4 harfli kelime `'A'` ile başlar ve biter. | **`PARCA-1 = 37`** |
| **T3** | `PUZZLE:S1:T3` | `T1` | Sayısal | Üç ardışık tam sayının toplamı `75` ise en büyük sayı kaçtır? | `26` | 1) Ortadaki sayı `75 / 3` olur. — 2) Sayılar `24, 25, 26`'dır. | **`PARCA-2 = 48`** |
| **T4** | `PUZZLE:S1:T4` | `T2` ve `T3` | Sayısal | İpucu Günlüğündeki `PARCA-1` ile `PARCA-2`'yi topla ve sonucu `2` ile çarp. | `170` | 1) Günlükteki sayılar `37` ve `48`'dir. — 2) `(37 + 48) × 2 = 85 × 2`. | **`SIFRE-KURALI: Her harfi alfabede 1 geri al`** |
| **T5** | `PUZZLE:S1:T5` | `T4` | Şifresi Çözülmüş İfade | Şifreli kelime `GJOBM`. Günlükteki kurala göre her harfi 1 geri kaydır (`G→F, J→I, O→N, B→A, M→L`). | `FINAL` | 1) `G→F, J→I, O→N...` şeklinde devam et. — 2) Kelime `'FIN...'` ile başlar. | **`TAMAMLANDI: Tüm istasyonlar çözüldü!`** |

### Doğrulama ve Puanlama Politikaları (Belgelenmiş Kurallar)
- **Boşluk Politikası:** Tüm cevap türlerinde başındaki ve sonundaki boşluklar (`trim()`) yok sayılır.
- **Kısa Metin (`ShortTextValidationStrategy`):** Büyük/küçük harf duyarsız (`uppercase(Locale.ROOT)`), ardışık iç boşluklar tek boşluğa indirgenir.
- **Sayısal (`NumericValidationStrategy`):** Hem `.` hem `,` ondalık ayırıcı kabul edilir; mutlak tolerans $\varepsilon = 0.001$ (`|input - expected| <= 0.001`).
- **Çoktan Seçmeli (`MultipleChoiceValidationStrategy`):** Seçenek anahtarı (`A`/`B`/`C`/`D`) büyük/küçük harf duyarsız olarak eşleştirilir.
- **Puanlama (`StandardScoringStrategy`):**

$$\text{GörevPuanı} = \max(0, 100 - 10H - 5W)$$

- *H*: İlk kez açılan farklı ipucu sayısı (aynı ipucunun tekrar görüntülenmesi *H* değerini artırmaz).
- *W*: Görev tamamlanmadan önce gönderilen yanlış cevap sayısı (geçersiz QR kodları *W* değerini artırmaz).
- Maksimum senaryo puanı: 5 × 100 = 500. Tamamlanmamış görevler `0` puan katkısı sağlar.

---

## Veritabanı Şeması (`SQLiteOpenHelper`)

```sql
CREATE TABLE sessions (
    session_id TEXT PRIMARY KEY,
    scenario_id TEXT NOT NULL,
    player_name TEXT NOT NULL,
    status TEXT NOT NULL,           -- 'ACTIVE' | 'COMPLETED'
    started_at INTEGER NOT NULL,
    completed_at INTEGER
);

CREATE TABLE task_progress (
    session_id TEXT NOT NULL,
    task_id TEXT NOT NULL,
    state TEXT NOT NULL,            -- 'LOCKED' | 'READY' | 'IN_PROGRESS' | 'COMPLETED'
    wrong_attempts INTEGER NOT NULL DEFAULT 0,
    awarded_score INTEGER NOT NULL DEFAULT 0,
    completed_at INTEGER,
    PRIMARY KEY (session_id, task_id),
    FOREIGN KEY (session_id) REFERENCES sessions(session_id) ON DELETE CASCADE
);

CREATE TABLE used_hints (
    session_id TEXT NOT NULL,
    task_id TEXT NOT NULL,
    hint_index INTEGER NOT NULL,    -- 0 veya 1
    revealed_at INTEGER NOT NULL,
    PRIMARY KEY (session_id, task_id, hint_index),
    FOREIGN KEY (session_id) REFERENCES sessions(session_id) ON DELETE CASCADE
);

CREATE TABLE clue_journal (
    session_id TEXT NOT NULL,
    task_id TEXT NOT NULL,
    clue_title TEXT NOT NULL,
    clue_text TEXT NOT NULL,
    discovered_at INTEGER NOT NULL,
    PRIMARY KEY (session_id, task_id),
    FOREIGN KEY (session_id) REFERENCES sessions(session_id) ON DELETE CASCADE
);
```

> [!NOTE]
> **Atomiklik ve Tek Seferlik Ödül Garantisi:**
> - `SqliteGameRepository.completeTaskAtomically(...)` tek bir `SQLiteDatabase` transaction içinde çalışır: önce görevin zaten `COMPLETED` olmadığını doğrular, sonra `task_progress` (durum + puan), `clue_journal` ve yeni açılan görevlerin `LOCKED -> READY` geçişlerini birlikte kaydeder.
> - Oturum toplam puanı hiçbir zaman artırılarak saklanmaz; her zaman kaydedilmiş `task_progress.awarded_score` değerlerinin toplamından hesaplanır.
> - `GameEventPublisher` olayları yalnızca repository çağrısı başarıyla tamamlandıktan sonra yayınlar.

---

## Faz Faz Uygulama Planı (Proposed Changes)

Her faz kendi içinde derlenebilir ve doğrulanabilir olacak şekilde 5 fazda ilerleyeceğiz:

---

### Faz 1 — Proje İskeleti ve Gradle Kurulumu
Android Kotlin + Jetpack Compose + Material 3 projesinin temel kurulumu.

#### [NEW] `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `local.properties`
- Gradle `9.3.1` + AGP `9.0.1` + Kotlin `2.2.21` + Compose BOM `2025.05.00` (sistemdeki önbellekle uyumlu sürümler).
- `local.properties` içinde `sdk.dir` tanımlanması.

#### [NEW] `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`
- Bağımlılıklar: Jetpack Compose Material 3, Navigation Compose, Lifecycle ViewModel Compose, CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`), ML Kit Barcode Scanning (`com.google.mlkit:barcode-scanning`), JUnit 4.
- Kamera izni (`CAMERA`) ve `android.hardware.camera` için `required="false"` (kamerasız cihaz/emülatörde kurulabilmesi için).

#### [NEW] `app/src/main/java/com/puzzlequest/MainActivity.kt`
- Minimum başlangıç Compose ekranı ile Gradle build doğrulaması.

---

### Faz 2 — Saf Kotlin Domain Katmanı, 6 GoF Deseni ve Kabul Testleri
Tüm oyun kurallarının Android bağımsız saf Kotlin modülünde geliştirilmesi ve test edilmesi.

#### [NEW] `app/src/main/java/com/puzzlequest/domain/model/Models.kt`
- `Scenario`, `TaskDefinition`, `AnswerType`, `MultipleChoiceOption`, `TaskStatus`, `TaskProgress`, `GameSession`, `ClueEntry`, `GameActionResult`.

#### [NEW] `app/src/main/java/com/puzzlequest/domain/builder/ScenarioBuilder.kt` *(Builder)*
- Akıcı API (`id`, `title`, `description`, `group(...) { task(...) }`, `build()`).
- Doğrulamalar:
  1. Yinelenen görev/grup tanımlayıcısı reddi (`DuplicateIdentifierException`).
  2. Bilinmeyen önkoşul referansı reddi (`UnknownPrerequisiteException`).
  3. Döngüsel önkoşul bağımlılığı reddi — 3 renkli DFS döngü algılama (`CircularPrerequisiteException`).

#### [NEW] `app/src/main/java/com/puzzlequest/domain/composite/TaskComponent.kt` *(Composite)*
- `interface TaskComponent` (`id`, `name`, `totalTaskCount()`, `completedTaskCount(progressMap)`, `completionRatio(progressMap)`, `allTaskIds()`).
- `class TaskLeaf(val task: TaskDefinition) : TaskComponent`
- `class TaskGroup(override val id: String, override val name: String, val children: List<TaskComponent>) : TaskComponent`

#### [NEW] `app/src/main/java/com/puzzlequest/domain/strategy/AnswerValidationStrategy.kt` & `ScoringStrategy.kt` *(Strategy)*
- `interface AnswerValidationStrategy { fun validate(userInput: String, task: TaskDefinition): Boolean }`
  - `MultipleChoiceValidationStrategy`
  - `NumericValidationStrategy(tolerance: Double = 0.001)`
  - `ShortTextValidationStrategy`
  - `AnswerValidatorRegistry` (cevap türüne göre strateji seçimi; yeni tür kayıt edilebilir).
- `interface ScoringStrategy { fun calculateScore(distinctHintsUsed: Int, wrongAttempts: Int): Int }`
  - `StandardScoringStrategy` (`max(0, 100 - 10 * H - 5 * W)`).

#### [NEW] `app/src/main/java/com/puzzlequest/domain/state/TaskState.kt` *(State)*
- `interface TaskState` (`status`, `onActivate(...)`, `onSubmitAnswer(...)`, `onRequestHint(...)`).
- `LockedState`: Başlatma, cevap ve ipucunu reddeder; karşılanmamış önkoşul listesini döner.
- `ReadyState`: Geçerli istasyon koduyla `IN_PROGRESS` geçişine izin verir; cevap ve ipucunu reddeder.
- `InProgressState`: Tekrar taramada ilerlemeyi korur; yanlış cevapta `wrongAttempts + 1` yapar; doğru cevapta `COMPLETED` geçişini tetikler; 2 ipucuna kadar ilk açılışta kayıt eder.
- `CompletedState`: Sonucu gösterir; yeni puan, yanlış deneme veya ipucu cezası işlemez.

#### [NEW] `app/src/main/java/com/puzzlequest/domain/observer/GameEvents.kt` *(Observer)*
- `sealed class GameEvent` (`SessionStarted`, `TaskStarted`, `HintRevealed`, `WrongAnswerRecorded`, `TaskCompleted`, `ScenarioCompleted`, `InvalidStationCode`).
- `interface GameEventListener { fun onGameEvent(event: GameEvent) }`
- `class GameEventPublisher` (`subscribe`, `unsubscribe`, `publish`).

#### [NEW] `app/src/main/java/com/puzzlequest/domain/adapter/StationCodeSource.kt` *(Adapter)*
- `data class ParsedStationCode(val scenarioId: String, val taskId: String, val rawCode: String)`
- `interface StationCodeSource { fun parseCode(): StationCodeParseResult }`
- `class ManualEntryCodeAdapter(private val rawText: String) : StationCodeSource`
- Ortak biçim doğrulayıcı: `PUZZLE:<scenarioId>:<taskId>` (doğru cevap içermez).

#### [NEW] `app/src/main/java/com/puzzlequest/domain/repository/GameRepository.kt` *(Repository Interface)*
- `createSession`, `getActiveSession`, `getSessionById`, `getSessionHistory`, `getTaskProgressMap`, `getUsedHints`, `getClueJournal`, `updateTaskState`, `recordWrongAttempt`, `recordHintIfNew`, `completeTaskAtomically`, `markSessionCompleted`.

#### [NEW] `app/src/main/java/com/puzzlequest/domain/engine/GameEngine.kt` & `domain/seed/DefaultScenarioFactory.kt`
- Tüm 6 GoF desenini ve `GameRepository`'yi orkestre eden ana uygulama motoru.
- `DefaultScenarioFactory`: Yukarıda tanımlı 5 görevli `S1` bulmaca senaryosunu `ScenarioBuilder` ile oluşturur.

#### [NEW] `app/src/test/java/com/puzzlequest/...` (JUnit Test Paketi)
- `ScenarioBuilderTest`: Yinelenen ID, eksik önkoşul, doğrudan/dolaylı döngüsel önkoşul reddi (**Kabul Kontrolü #6**).
- `CompositeProgressTest`: Grup hiyerarşisinin önkoşullardan bağımsızlığı ve özyinelemeli ilerleme hesabı.
- `TaskStateAndScoringTest`: `T2`/`T3` paralel çözüm + `T4` kilit kuralı (**#1**), yanlış cevap ve geçersiz kod davranışları (**#2**), aynı ipucunu tekrar açmada sıfır ekstra ceza (**#3**), tekrarlanan doğru cevap/taramada sıfır ekstra puan (**#4**), Observer olaylarının yalnızca kayıttan sonra yayınlanması.
- `AdapterAndStrategyTest`: Manuel & QR adapter ortak akışı + 3 cevap stratejisi (boşluk, büyük/küçük harf, sayısal tolerans).

---

### Faz 3 — SQLite Repository Katmanı ve Kalıcılık Testleri

#### [NEW] `app/src/main/java/com/puzzlequest/data/sqlite/PuzzleDbHelper.kt`
- `SQLiteOpenHelper` ile 4 tablonun oluşturulması ve `PRAGMA foreign_keys = ON` etkinleştirilmesi.

#### [NEW] `app/src/main/java/com/puzzlequest/data/sqlite/SqliteGameRepository.kt`
- `GameRepository` arayüzünün tam SQLite implementasyonu.
- Atomik `completeTaskAtomically` transaction'ı ve `used_hints` üzerinde `INSERT OR IGNORE` ile idempotent ipucu kaydı.
- Toplam puanın her zaman persisted `task_progress` satırlarından hesaplanması.

#### [NEW] `app/src/main/java/com/puzzlequest/data/scanner/QrScannerCodeAdapter.kt`
- ML Kit `Barcode` çıktısını (`rawValue`) `StationCodeSource` arayüzüne uyarlayan somut Adapter sınıfı.

#### [NEW] `app/src/androidTest/java/com/puzzlequest/SqlitePersistenceTest.kt`
- Gerçek Android SQLite üzerinde **Kabul Kontrolü #5** doğrulaması: oturum oluştur -> görev çöz + yanlış yap + ipucu aç -> yeni repository/engine örneği aç (uygulama yeniden başlatma simülasyonu) -> tüm durum, puan, yanlış sayısı, ipuçları ve günlük birebir geri yüklenir.

---

### Faz 4 — MVVM ViewModel ve 6 Ekranlı Jetpack Compose UI

#### [NEW] `app/src/main/java/com/puzzlequest/ui/viewmodel/GameViewModel.kt` & `ui/state/GameUiState.kt`
- `GameEventListener` olarak `GameEventPublisher`'a abone olur; olay geldiğinde `StateFlow<GameUiState>` günceller ve kullanıcıya anlaşılır bildirim/banner mesajı gösterir.
- Yükleme (`isLoading`), hata (`errorMessage`), kamera durumu (`CameraStatus`) yönetimini açıkça taşır.

#### [NEW] `app/src/main/java/com/puzzlequest/ui/screens/` (6 Ekran)
1. `HomeScreen.kt`: Senaryo kartı, **"Yeni Oyun Başlat"** (önceki oturumu geçmişte korur), **"Mevcut Oyuna Devam Et"** (aktif oturum varsa ilerleme özetiyle).
2. `TaskListScreen.kt`: Composite gruplarına (`Keşif Bölümü`, `Final Bölümü`) göre gruplanmış görev kartları; her grup için ilerleme çubuğu; her görevde durum rozeti (`Kilitli`/`Hazır`/`Devam Ediyor`/`Tamamlandı`), önkoşul bilgisi ve kazanılan puan.
3. `ScannerScreen.kt`: CameraX + ML Kit canlı QR tarama önizlemesi + **kamera izni reddedildi / kamera yok** durumları için açıklayıcı durum ekranı + aynı `StationCodeSource` (Adapter) üzerinden çalışan **Elle İstasyon Kodu Girişi** alanı.
4. `TaskDetailScreen.kt`: Görev sorusu, cevap türüne özgü dinamik giriş (Çoktan seçmeli radio butonları, Sayısal klavyeli giriş, Metin girişi), 2 adet ipucu kartı (kilitli/açık durum ve ceza uyarısı), anlık yanlış deneme ve puan önizlemesi.
5. `ClueJournalScreen.kt`: Tamamlanan görevlerden toplanan ipucu parçalarının (`PARCA-1`, `PARCA-2`, `SIFRE-KURALI` vb.) düzenli günlüğü.
6. `ResultsHistoryScreen.kt`: Mevcut oturum final puan özeti + geçmiş oturumlar listesi (tarih, durum, toplam puan, tamamlanan görev sayısı).

---

### Faz 5 — Teslim Materyalleri, QR İstasyon Kartları, README ve Tasarım Dokümanı Hazırlığı

#### [NEW] `docs/qr_cards/` (5 adet okunabilir QR PNG + yazdırılabilir `qr_cards.html`)
- `PUZZLE:S1:T1` .. `PUZZLE:S1:T5` için yüksek kontrastlı, telefon ve emülatör kamerasıyla taranabilir QR kartları + kısa öğretim elemanı cevap anahtarı (`docs/ANSWER_KEY.md`).

#### [NEW] `README.md`
- Seçilen araçlar/sürümler, kurulum/çalıştırma adımları, desteklenen cihaz/emülatör, QR kütüphanesi entegrasyonu, cevap doğrulama politikaları, kabul kontrolleri sonuçları ve yapay zekâ kullanım açıklaması.

#### [NEW] `docs/DESIGN_DOCUMENT.md` *(PDF'e dönüştürmeye hazır)*
- Mimari açıklama, SQLite veri modeli, 6 GoF + Repository + MVVM desenlerinin her biri için: **Tasarım Problemi**, **Sınıf/Arayüz Rolleri**, **Çalışan Kullanım Senaryosu**, **Genişletilebilirlik** (yeni görev türü / yeni giriş yöntemi / yeni puanlama kuralı ekleme), **Bilinen Sınırlılıklar**, **Mermaid/UML Sınıf Diyagramı**, **State Diyagramı** ve **Sequence Diyagramı**.

---

## Doğrulama Planı (Verification Plan)

### Otomatik Testler
1. **Saf Kotlin Domain & Desen Birim Testleri (Faz 2):**
   - Komut: `.\gradlew.bat testDebugUnitTest` (JDK 21 `jbr` ile)
   - Doğrulananlar: 6 Zorunlu Kabul Kontrolünden #1, #2, #3, #4, #6 + Builder/Composite/State/Strategy/Observer/Adapter birim testleri.
2. **APK Derleme & SQLite Kalıcılık Testi (Faz 3 & 4):**
   - Komut: `.\gradlew.bat assembleDebug`
   - Emülatörde (`Pixel_7` veya `CENG301_Pixel9`) enstrümante test: `.\gradlew.bat connectedDebugAndroidTest` (**Kabul Kontrolü #5** — SQLite kalıcılık).

### Manuel Doğrulama (Emülatör / Cihaz Gösterimi)
1. Uygulamayı başlat -> `T1` **Hazır**, `T2..T5` **Kilitli** görünür.
2. `T4` kodunu (`PUZZLE:S1:T4`) tarat/gir -> kilitli kalır, eksik önkoşullar (`T2`, `T3`) gösterilir.
3. Hatalı kod (`INVALID_CODE`) gir -> açık hata mesajı çıkar, puan/yanlış sayısı değişmez.
4. `T1`'i başlat, 1 ipucu aç (tekrar açıldığında ceza artmadığını gör), 1 yanlış + 1 doğru cevap ver -> `85` puan kaydedilir; `T2` ve `T3` açılır.
5. `T3`'ü `T2`'den önce çöz, ardından `T2`'yi çöz -> ancak ikisi de bitince `T4` açılır.
6. Uygulamayı tamamen kapatıp tekrar aç -> **Devam Et** ile ilerleme, puanlar ve İpucu Günlüğünün eksiksiz geri yüklendiğini doğrula.
7. `T4` ve `T5`'i çözüp oturumu tamamla -> **Yeni Oyun** başlatınca eski oturumun **Geçmiş** ekranında saklandığını gör.

---

## Kullanıcı Onayı Beklenen Noktalar

> [!TIP]
> Bu planı inceledikten sonra:
> 1. Bulmaca soruları, 6 GoF + Repository + MVVM desen dağılımı ve 5 fazlı yol haritası için onayını veya istediğin değişiklikleri yaz.
> 2. Onayının ardından **Faz 1** ile doğrudan başlayalım ve her faz sonunda test/derleme çıktılarıyla birlikte ilerleyelim.
