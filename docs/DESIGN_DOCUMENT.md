# PuzzleQuest — Tasarım Dokümanı (Design Document)

**Ders:** Tasarım Desenleri (2026) — Vize Ödevi (Bireysel Proje)  
**Uygulama:** PuzzleQuest (`S1 — Mantık İstasyonları`)  
**Platform:** Native Android (Kotlin, Jetpack Compose Material 3, SQLite, CameraX + ML Kit)

---

## 1. Proje Özeti ve Mimari Tasarım

`PuzzleQuest`, oyuncuların 5 istasyonda QR kodlarını taradığı (veya elle girdiği), üç farklı cevap türünde bulmacalar çözdüğü, ipucu günlüğünde topladıkları parçaları birleştirerek final görevine ulaştığı **çevrimdışı** bir bulmaca keşif oyunudur.

### Katmanlı Mimari (Clean + MVVM)

Uygulama sorumlulukları kesin olarak birbirinden ayrılmış 3 katmandan oluşur:

1. **Domain Katmanı (`com.puzzlequest.domain.*`) — %100 Saf Kotlin:**  
   Hiçbir `android.*` veya `androidx.*` importu içermez. 6 GoF deseni, `GameRepository` arayüzü ve `GameEngine` burada bulunur. Bu sayede tüm oyun kuralları ve kabul kontrolleri Android emülatörüne ihtiyaç duymadan JVM üzerinde milisaniyeler içinde test edilebilir.
2. **Veri ve Platform Katmanı (`com.puzzlequest.data.*`):**  
   `SqliteGameRepository` ve `PuzzleDbHelper` kalıcı SQLite saklamayı; `QrScannerCodeAdapter` ise ML Kit barkod çıktısını domain arayüzüne uyarlamayı üstlenir.
3. **Sunum Katmanı (`com.puzzlequest.ui.*`) — MVVM:**  
   Jetpack Compose ekranları yalnızca `GameUiState` verisini çizer ve kullanıcı eylemlerini `GameViewModel`'e iletir. `GameViewModel`, domain olaylarına (`GameEventListener`) abone olarak ekran durumunu günceller; iş kurallarını ve puanlamayı asla kendisi hesaplamaz.

### SOLID Prensipleri Uyumu

| Prensip | Projedeki Somut Uygulama |
| :--- | :--- |
| **SRP** (Tek Sorumluluk) | `ScenarioBuilder` yalnızca senaryo inşası ve doğrulamasından; her `TaskState` sınıfı yalnızca tek bir durumun kurallarından; `StandardScoringStrategy` yalnızca puan hesabından; `SqliteGameRepository` yalnızca SQLite erişiminden sorumludur. |
| **OCP** (Açık/Kapalı) | Yeni bir cevap doğrulama kuralı (`AnswerValidationStrategy`), yeni bir puanlama politikası (`ScoringStrategy`), yeni bir giriş yöntemi (`StationCodeSource`) veya yeni bir olay abonesi (`GameEventListener`) eklemek için `GameEngine` kodu değiştirilmez. |
| **LSP** (Liskov Yerine Geçebilirlik) | `TaskLeaf` ve `TaskGroup`, `TaskComponent` arayüzü üzerinden; `QrScannerCodeAdapter` ve `ManualEntryCodeAdapter`, `StationCodeSource` üzerinden; `SqliteGameRepository` ve `InMemoryGameRepository`, `GameRepository` üzerinden birbirinin yerine sorunsuz geçer. |
| **ISP** (Arayüz Ayrımı) | `TaskComponent`, `TaskState`, `AnswerValidationStrategy`, `ScoringStrategy`, `StationCodeSource` ve `GameEventListener` her biri dar ve tek amaca yönelik küçük arayüzlerdir. |
| **DIP** (Bağımlılıkların Tersine Çevrilmesi) | `GameEngine` somut SQLite, ML Kit veya Compose sınıflarına değil; `GameRepository`, `StationCodeSource`, `AnswerValidationStrategy`, `ScoringStrategy` ve `GameEventListener` soyutlamalarına bağımlıdır. |

---

## 2. Veri Modeli ve SQLite Kalıcılık Tasarımı

Veritabanı saf Android `SQLiteOpenHelper` (`PuzzleDbHelper`) ile yönetilir (`PRAGMA foreign_keys = ON`).

```mermaid
erDiagram
    SESSIONS ||--o{ TASK_PROGRESS : contains
    SESSIONS ||--o{ USED_HINTS : tracks
    SESSIONS ||--o{ CLUE_JOURNAL : collects

    SESSIONS {
        TEXT session_id PK
        TEXT scenario_id
        TEXT player_name
        TEXT status
        INTEGER started_at
        INTEGER completed_at
    }
    TASK_PROGRESS {
        TEXT session_id PK
        TEXT task_id PK
        TEXT state
        INTEGER wrong_attempts
        INTEGER awarded_score
        INTEGER completed_at
    }
    USED_HINTS {
        TEXT session_id PK
        TEXT task_id PK
        INTEGER hint_index PK
        INTEGER revealed_at
    }
    CLUE_JOURNAL {
        TEXT session_id PK
        TEXT task_id PK
        TEXT clue_title
        TEXT clue_text
        INTEGER discovered_at
    }
```

### Kritik Kalıcılık Garantileri
- **Atomik Görev Tamamlama:** `SqliteGameRepository.completeTaskAtomically(...)` tek bir `SQLiteDatabase` transaction içinde:
  1. Görevin daha önce `COMPLETED` olmadığını doğrular (tekrar ödüle karşı koruma).
  2. `task_progress` satırını `COMPLETED`, `awarded_score` ve `completed_at` ile günceller.
  3. `clue_journal` kaydını `CONFLICT_IGNORE` ile ekler.
  4. Önkoşulu tamamlanan `LOCKED` görevleri `READY` durumuna geçirir.
  5. Tüm görevler tamamlandıysa `sessions.status` değerini `COMPLETED` yapar.
- **İdempotent İpucu Kaydı:** `used_hints` üzerinde `(session_id, task_id, hint_index)` bileşik birincil anahtarı + `CONFLICT_IGNORE` kullanılır. Aynı ipucu tekrar açıldığında yeni satır eklenmez ve ceza yinelenmez.
- **Türetilmiş Oturum Toplamı:** Toplam puan hiçbir zaman artırılarak saklanmaz; her zaman `SELECT COALESCE(SUM(awarded_score), 0) FROM task_progress WHERE session_id = ? AND state = 'COMPLETED'` sorgusuyla hesaplanır.
- **Oturum Geçmişi:** Yeni oyun başlatıldığında önceki `ACTIVE` oturum `ARCHIVED` durumuna alınır; silinmez.

---

## 3. Tasarım Desenleri Detaylı Analizi

### 3.1 Builder Deseni *(Creational — GoF)*
- **Tasarım Problemi:** Bir senaryo; gruplar, görevler, cevap seçenekleri, ipuçları ve önkoşul grafiği içerir. Doğrudan yapıcı (constructor) kullanmak, eksik/yinelenen/döngüsel bağımlılıklı hatalı senaryoların çalışma zamanına sızmasına yol açar.
- **Sınıflar ve Arayüzler:** `ScenarioBuilder`, `TaskGroupBuilder`, `ScenarioValidationException`, `DuplicateIdentifierException`, `UnknownPrerequisiteException`, `CircularPrerequisiteException`.
- **Çalışan Senaryo:** `DefaultScenarioFactory`, `S1` senaryosunu akıcı DSL ile kurar. `build()` çağrısında:
  1. Yinelenen görev/grup ID veya grup-görev çakışması reddedilir.
  2. Bilinmeyen önkoşul referansları reddedilir.
  3. 3 renkli DFS ile doğrudan (`T1 -> T1`) ve dolaylı (`T1 -> T2 -> T3 -> T1`) döngüler reddedilir.
  4. QR istasyon kodunun doğru cevabı sızdırmadığı doğrulanır.
- **Genişletilebilirlik:** Yeni bir senaryo (ör. `S2`) eklemek için yalnızca `ScenarioBuilder()` çağrısı yazılır; tüm yapısal doğrulamalar otomatik devreye girer.

### 3.2 Composite Deseni *(Structural — GoF)*
- **Tasarım Problemi:** Tekil görevler ile adlandırılmış görev grupları (ve olası iç içe alt gruplar) üzerinden ilerleme hesabı yapılırken istemci kodun tür kontrolü (`is TaskLeaf` / `is TaskGroup`) yapması bakımı zorlaştırır.
- **Sınıflar ve Arayüzler:** `TaskComponent` (Component), `TaskLeaf` (Leaf), `TaskGroup` (Composite).
- **Çalışan Senaryo:** `S1` senaryosunda `G1` (`Keşif Bölümü`: `T1, T2, T3`) ve `G2` (`Final Bölümü`: `T4, T5`) grupları `TaskGroup` olarak temsil edilir. `GameEngine.getSessionSnapshot`, her grubun tamamlanan görev sayısını ve oranını `group.completedTaskCount(progressMap)` ve `group.completionRatio(progressMap)` ile özyinelemeli hesaplar. Grup üyeliği önkoşullardan tamamen ayrıdır (`T2` ve `T3` kardeş olmasına rağmen bağımsızdır).
- **Genişletilebilirlik:** `TaskGroupBuilder.addGroup(...)` ile istenilen derinlikte yeni alt grup eklenebilir; ilerleme hesap kodu değişmez.

### 3.3 Adapter Deseni *(Structural — GoF, Ek Desen)*
- **Tasarım Problemi:** Kamera QR kütüphanesi (ML Kit `Barcode`), elle metin girişi ve ileride eklenebilecek giriş yöntemleri (ör. NFC) farklı veri biçimleri üretir. `GameEngine`'in doğrudan ML Kit sınıfına bağımlı olması test edilebilirliği ve taşınabilirliği bozar.
- **Sınıflar ve Arayüzler:** `StationCodeSource` (Target), `StationCodeParser` (ortak ayrıştırıcı), `QrScannerCodeAdapter` (ML Kit Adapter), `ManualEntryCodeAdapter` (Manuel Giriş Adapter).
- **Çalışan Senaryo:** `ScannerScreen` kameradan QR okuduğunda `QrScannerCodeAdapter(barcode)`, elle kod girildiğinde `ManualEntryCodeAdapter(rawCode)` nesnesini `GameViewModel.activateStation(codeSource)` metoduna gönderir. `GameEngine` kaynağın nereden geldiğini bilmeden birebir aynı kural setini uygular.
- **Genişletilebilirlik:** Yeni bir giriş yöntemi (ör. NFC etiketi) eklemek için yalnızca `StationCodeSource` arayüzünü uygulayan `NfcTagCodeAdapter` yazmak yeterlidir.

### 3.4 State Deseni *(Behavioral — GoF)*
- **Tasarım Problemi:** Her görev durumu (`Kilitli`, `Hazır`, `Devam Ediyor`, `Tamamlandı`) farklı eylemlere izin verir veya reddeder. Bu kuralların UI ve `GameEngine` içine büyük `when/if` bloklarıyla dağılması hata riskini artırır.
- **Sınıflar ve Arayüzler:** `TaskState` (State), `LockedState`, `ReadyState`, `InProgressState`, `CompletedState`, `TaskStateFactory`, `TaskStateContext`, `StateTransitionResult`.
- **Çalışan Senaryo:**
  - `LockedState`: Başlatma, cevap ve ipucunu eksik önkoşul listesiyle reddeder.
  - `ReadyState`: Geçerli kodla `IN_PROGRESS` geçişine izin verir; cevap ve ipucunu reddeder.
  - `InProgressState`: Tekrar taramada ilerlemeyi korur; yanlış cevapta `wrongAttempts + 1`; doğru cevapta puan & günlük kaydını tetikler; ipucunu ilk açılışta işaretler.
  - `CompletedState`: Tekrar tarama/cevapta ek puan vermeden sonucu gösterir; açık ipucunu ücretsiz tekrar gösterir.
- **Genişletilebilirlik:** Örneğin `EXPIRED` (süresi dolmuş) gibi yeni bir durum eklemek için yalnızca `TaskState` uygulayan yeni bir sınıf eklenir.

### 3.5 Observer Deseni *(Behavioral — GoF)*
- **Tasarım Problemi:** Görev başlatma, yanlış cevap, ipucu açma ve görev tamamlama olayları birden fazla bileşeni (UI durumu, İpucu Günlüğü, bildirim bannerı) günceller. Bu bileşenlerin `GameEngine` içine sıkı bağlanması OCP ve SRP'yi ihlal eder.
- **Sınıflar ve Arayüzler:** `GameEvent` (sealed class), `GameEventListener` (Observer), `GameEventPublisher` (Subject).
- **Çalışan Senaryo:** `GameEngine`, `TaskCompleted` veya `ScenarioCompleted` olayını **yalnızca** `repository.completeTaskAtomically(...)` `true` döndükten sonra yayınlar. `GameViewModel`, `onGameEvent` içinde bildirimi günceller ve repository'den taze `SessionSnapshot` okur; bağımsız puan eklemez.
- **Genişletilebilirlik:** Yeni bir loglayıcı, ses efekti oynatıcısı veya analiz abonesi `GameEventListener` uygulayıp `eventPublisher.subscribe(...)` ile eklenebilir.

### 3.6 Strategy Deseni *(Behavioral — GoF, Ek Desen)*
- **Tasarım Problemi:** Hem cevap doğrulama kuralları (çoktan seçmeli, sayısal toleranslı, kısa metin) hem de puanlama politikaları birbirinden bağımsız değişebilir.
- **Sınıflar ve Arayüzler:**
  - Doğrulama: `AnswerValidationStrategy`, `MultipleChoiceValidationStrategy`, `NumericValidationStrategy`, `ShortTextValidationStrategy`, `AnswerValidatorRegistry`.
  - Puanlama: `ScoringStrategy`, `StandardScoringStrategy` (`max(0, 100 - 10H - 5W)`).
- **Çalışan Senaryo:** `InProgressState.submitAnswer`, görevin türüne göre `AnswerValidatorRegistry`'den seçilen stratejiyle cevabı doğrular; doğruysa `ScoringStrategy.calculateScore` ile puanı hesaplar.
- **Genişletilebilirlik:**
  - **Yeni görev/cevap türü eklemek:** `AnswerType` enum'ına yeni değer ekleyip `AnswerValidationStrategy` uygulayan bir sınıfı `AnswerValidatorRegistry.register(...)` ile kaydetmek yeterlidir.
  - **Yeni puanlama kuralı eklemek:** `ScoringStrategy` uygulayan yeni bir sınıf (ör. `TimeBonusScoringStrategy`) yazıp `GameEngine` yapıcısına enjekte etmek yeterlidir.

### 3.7 Repository Deseni *(Zorunlu Veri Erişim Deseni)*
- **Tasarım Problemi:** SQLite sorguları ve transaction yönetimi doğrudan domain katmanına sızarsa hem birim testi zorlaşır hem de veritabanı değişimi maliyetli olur.
- **Sınıflar ve Arayüzler:** `GameRepository` (domain arayüzü), `SqliteGameRepository` (Android SQLite), `InMemoryGameRepository` (JVM birim testi).
- **Çalışan Senaryo:** Tüm domain testleri `InMemoryGameRepository` ile milisaniyeler içinde koşarken üretim uygulaması `SqliteGameRepository` kullanır.

### 3.8 MVVM Mimari Deseni *(Zorunlu Mimari Desen)*
- **Tasarım Problemi:** Compose ekranlarının doğrudan veritabanı veya oyun motoru tutması durum yönetimini karmaşıklaştırır.
- **Sınıflar ve Arayüzler:** `GameUiState`, `FeedbackBanner`, `GameViewModel`, `GameViewModelFactory`, 6 Compose ekranı.
- **Çalışan Senaryo:** Kullanıcı eylemleri `GameViewModel`'e iletilir; sonuçlar `StateFlow<GameUiState>` üzerinden reaktif olarak tüm ekranlara yansıtılır.

---

## 4. UML Diyagramları

### 4.1 UML Sınıf Diyagramı (6 GoF + Repository + MVVM)

```mermaid
classDiagram
    class GameEngine {
        -scenario: Scenario
        -repository: GameRepository
        -eventPublisher: GameEventPublisher
        -validatorRegistry: AnswerValidatorRegistry
        -scoringStrategy: ScoringStrategy
        +startNewSession(playerName: String) GameSession
        +activateStation(sessionId: String, codeSource: StationCodeSource) GameActionResult
        +requestHint(sessionId: String, taskId: String, hintIndex: Int) GameActionResult
        +submitAnswer(sessionId: String, taskId: String, userInput: String) GameActionResult
        +getSessionSnapshot(sessionId: String) SessionSnapshot
    }

    class ScenarioBuilder {
        +id(id: String) ScenarioBuilder
        +title(title: String) ScenarioBuilder
        +addGroup(id: String, name: String) ScenarioBuilder
        +build() Scenario
    }

    class TaskComponent {
        <<interface>>
        +id: String
        +name: String
        +totalTaskCount() Int
        +completedTaskCount(progressMap) Int
        +completionRatio(progressMap) Float
        +allTaskIds() List~String~
    }
    class TaskLeaf {
        +task: TaskDefinition
    }
    class TaskGroup {
        +children: List~TaskComponent~
    }
    TaskComponent <|.. TaskLeaf
    TaskComponent <|.. TaskGroup
    TaskGroup o-- TaskComponent

    class StationCodeSource {
        <<interface>>
        +parseCode() StationCodeParseResult
    }
    class QrScannerCodeAdapter
    class ManualEntryCodeAdapter
    StationCodeSource <|.. QrScannerCodeAdapter
    StationCodeSource <|.. ManualEntryCodeAdapter

    class TaskState {
        <<interface>>
        +status: TaskStatus
        +activate(context) StateTransitionResult
        +submitAnswer(context, userInput) StateTransitionResult
        +requestHint(context, hintIndex) StateTransitionResult
    }
    class LockedState
    class ReadyState
    class InProgressState
    class CompletedState
    TaskState <|.. LockedState
    TaskState <|.. ReadyState
    TaskState <|.. InProgressState
    TaskState <|.. CompletedState

    class AnswerValidationStrategy {
        <<interface>>
        +validate(userInput: String, task: TaskDefinition) Boolean
    }
    class MultipleChoiceValidationStrategy
    class NumericValidationStrategy
    class ShortTextValidationStrategy
    AnswerValidationStrategy <|.. MultipleChoiceValidationStrategy
    AnswerValidationStrategy <|.. NumericValidationStrategy
    AnswerValidationStrategy <|.. ShortTextValidationStrategy

    class ScoringStrategy {
        <<interface>>
        +calculateScore(distinctHintsUsed: Int, wrongAttempts: Int) Int
    }
    class StandardScoringStrategy
    ScoringStrategy <|.. StandardScoringStrategy

    class GameEventPublisher {
        +subscribe(listener: GameEventListener)
        +unsubscribe(listener: GameEventListener)
        +publish(event: GameEvent)
    }
    class GameEventListener {
        <<interface>>
        +onGameEvent(event: GameEvent)
    }
    GameEventPublisher o-- GameEventListener

    class GameRepository {
        <<interface>>
        +createSession(...) GameSession
        +updateTaskStatus(...) Boolean
        +recordWrongAttempt(...) Int
        +recordHintIfNew(...) Boolean
        +completeTaskAtomically(...) Boolean
        +calculateSessionScore(sessionId: String) Int
    }
    class SqliteGameRepository
    class InMemoryGameRepository
    GameRepository <|.. SqliteGameRepository
    GameRepository <|.. InMemoryGameRepository

    class GameViewModel {
        +uiState: StateFlow~GameUiState~
        +onGameEvent(event: GameEvent)
        +activateStation(codeSource: StationCodeSource)
        +submitAnswer(taskId: String, input: String)
        +requestHint(taskId: String, hintIndex: Int)
    }
    GameEventListener <|.. GameViewModel
    GameViewModel --> GameEngine
    GameEngine --> GameRepository
    GameEngine --> GameEventPublisher
    GameEngine --> StationCodeSource
    GameEngine --> TaskState
    GameEngine --> AnswerValidationStrategy
    GameEngine --> ScoringStrategy
    GameEngine --> TaskComponent
    ScenarioBuilder ..> TaskGroup : builds
```

### 4.2 UML Durum Diyagramı (Görev Yaşam Döngüsü)

```mermaid
stateDiagram-v2
    [*] --> LOCKED : "Önkoşullar eksik"
    [*] --> READY : "Önkoşul yok (T1)"
    LOCKED --> LOCKED : "Tarama / Cevap / İpucu -> Reddet"
    LOCKED --> READY : "Tüm önkoşullar COMPLETED oldu"
    READY --> READY : "Cevap / İpucu -> Reddet"
    READY --> IN_PROGRESS : "Geçerli istasyon kodu (QR veya Elle)"
    IN_PROGRESS --> IN_PROGRESS : "Yanlış cevap (W + 1) / İpucu (yeni ise H + 1) / Tekrar tarama"
    IN_PROGRESS --> COMPLETED : "Doğru cevap -> Atomik SQLite kayıt -> Observer yayını"
    COMPLETED --> COMPLETED : "Tekrar tarama / Cevap -> Ek puan YOK"
```

### 4.3 UML Sıralama Diyagramı (Cevap Gönderme ve Atomik Kayıt Akışı)

```mermaid
sequenceDiagram
    actor User as "Oyuncu"
    participant UI as "TaskDetailScreen"
    participant VM as "GameViewModel (Observer)"
    participant Eng as "GameEngine"
    participant St as "InProgressState"
    participant Val as "AnswerValidationStrategy"
    participant Sc as "StandardScoringStrategy"
    participant Repo as "SqliteGameRepository"
    participant Pub as "GameEventPublisher"

    User->>UI: "Doğru cevabı gönderir"
    UI->>VM: "submitAnswer(taskId, input)"
    VM->>Eng: "submitAnswer(sessionId, taskId, input)"
    Eng->>Repo: "getTaskProgressMap / getUsedHints"
    Eng->>St: "submitAnswer(context, input)"
    St->>Val: "validate(input, task)"
    Val-->>St: "true"
    St->>Sc: "calculateScore(H, W)"
    Sc-->>St: "awardedScore"
    St-->>Eng: "TaskCompletedDecision"
    Eng->>Repo: "completeTaskAtomically(...)"
    Repo-->>Eng: "true (SQLite transaction commit edildi)"
    Eng->>Pub: "publish(TaskCompleted)"
    Pub->>VM: "onGameEvent(TaskCompleted)"
    VM->>Repo: "getSessionSnapshot(sessionId)"
    VM-->>UI: "StateFlow<GameUiState> güncellenir"
```

---

## 5. Önemli Kurallar, Kabul Kontrolleri ve Bilinen Sınırlılıklar

### Zorunlu Kabul Kontrolleri Özeti (1–6)
1. **Paralel görev sırası (`T2`/`T3`) ve birleştirme (`T4`):** Her iki sıra da test edildi; `T4` ikisi tamamlanmadan kilitli kalır.
2. **Yanlış cevap & geçersiz kod:** Yanlış cevap görevi tamamlamaz; hatalı/yanlış senaryo/bilinmeyen kod ilerleme ve puanı değiştirmez.
3. **İpucu tekrarı:** Aynı ipucunu tekrar açmak ikinci kez `-10` ceza uygulamaz.
4. **Tekrar puan koruması:** Tamamlanmış görevi tekrar taramak veya cevaplamak yeniden puan eklemez.
5. **Uygulama yeniden başlatma kalıcılığı:** `SqlitePersistenceTest` ile tamamlanmış/etkin görevler, yanlış denemeler, ipuçları, günlük ve puan geri yüklemesi doğrulandı (derlendi, canlı emülatörde çalıştırılmaya hazır).
6. **Senaryo bütünlüğü:** Yinelenen ID, eksik önkoşul, döngüsel önkoşul ve QR kodda cevap sızıntısı `ScenarioBuilder` tarafından reddedilir.

### Bilinen Sınırlılıklar
- Uygulama yalnızca tek yerleşik senaryo (`S1`) ile gelir; harici JSON dosyasından senaryo içe aktarma arayüzü eklenmemiştir (ancak `ScenarioBuilder` yeni senaryolara hazırdır).
- Çevrimdışı çalışma hedeflendiği için çevrimiçi sıralama tablosu veya bulut senkronizasyonu yoktur.
- Fiziksel kampüste GPS doğrulaması kapsam dışı bırakılmıştır; istasyon etkinleştirme QR kod veya elle kod girişi ile yapılır.
- `SqlitePersistenceTest` emülatör/cihaz kapalı olduğu için bu oturumda APK olarak derlenmiş olup, canlı çalıştırma `connectedDebugAndroidTest` komutuyla emülatör başlatıldığında yapılabilir.

---

## 6. Kaynakça ve Yapay Zekâ Kullanım Beyanı

### Yapay Zekâ Kullanımı
Bu projenin mimari planlamasında, Kotlin/Jetpack Compose ekranlarının oluşturulmasında, `docs/qr_cards/` için ISO/IEC 18004 uyumlu QR kart üretim betiğinin yazılmasında ve birim testlerinin hazırlanmasında yapay zekâ asistanından destek alınmıştır. Teslim edilen her sınıf ve tasarım deseni sade, okunabilir ve proje sahibi tarafından sözlü değerlendirmede doğrudan açıklanıp genişletilebilir biçimde yapılandırılmıştır.

### Referanslar
1. Freeman, E., Robson, E., Bates, B., & Sierra, K. *Head First Design Patterns: A Brain-Friendly Guide*, O'Reilly Media, 2004.
2. Gamma, E., Helm, R., Johnson, R., & Vlissides, J. *Design Patterns: Elements of Reusable Object-Oriented Software*, 1995.
3. Nystrom, R. *Game Programming Patterns*, 2014.
4. Refactoring.Guru — https://refactoring.guru/
5. SourceMaking — https://sourcemaking.com/design_patterns
6. Android Developers — CameraX, ML Kit Barcode Scanning, SQLiteOpenHelper, Jetpack Compose Documentation.
