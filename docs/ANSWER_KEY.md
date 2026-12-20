# Öğretim Elemanı Cevap Anahtarı ve Kabul Kontrolleri

Bu dosya, **PuzzleQuest (`S1 — Mantık İstasyonları`)** senaryosunun başlangıç verilerini, doğru cevaplarını, ipuçlarını, istasyon QR kodlarını ve zorunlu kabul kontrollerinin sonuçlarını içerir.

## 1. Senaryo Yapısı (`S1`)

- **Grup `G1` — Keşif Bölümü:** `T1`, `T2`, `T3` *(Grup üyeliği örtük önkoşul oluşturmaz; `T2` ve `T3` birbirinden bağımsızdır.)*
- **Grup `G2` — Final Bölümü:** `T4`, `T5`
- **Önkoşul Bağımlılıkları:**
  - `T1`: Yok (başlangıçta `READY`)
  - `T2`: `T1`
  - `T3`: `T1`
  - `T4`: `T2` ve `T3`
  - `T5`: `T4`

## 2. İstasyon QR Kodları, Sorular, Cevaplar ve İpuçları

| Görev | QR İstasyon Kodu | Önkoşul | Cevap Türü | Soru | Doğru Cevap | İpucu 1 (`-10p`) | İpucu 2 (`-10p`) | Günlüğe Eklenen Parça |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **T1** (`Örüntü`) | `PUZZLE:S1:T1` | Yok | Çoktan Seçmeli | `2, 6, 12, 20, 30, ?` (`A) 38`, `B) 40`, `C) 42`, `D) 44`) | **`C`** (`42`) | Ardışık terimler arasındaki farklara bakın: `+4, +6, +8, +10...` | Bir sonraki artış `+12` olacaktır: `30 + 12 = ?` | `Yönlendirme Notu`: *"T2 ve T3 açıldı. İkisinden alacağın kod parçalarını T4'te birleştireceksin."* |
| **T2** (`Akrostiş`) | `PUZZLE:S1:T2` | `T1` | Kısa Metin | Her kelimenin baş harfini sırayla birleştirin: **A**lfa, **L**ogik, **F**ark, **A**dım | **`ALFA`** | Sadece her kelimenin ilk harfini yan yana yazın. | 4 harfli kelime `'A'` ile başlar ve `'A'` ile biter. | `PARCA-1 = 37` |
| **T3** (`Denklem`) | `PUZZLE:S1:T3` | `T1` | Sayısal | Üç ardışık tam sayının toplamı `75` ise en büyük sayı kaçtır? | **`26`** | Ortadaki sayı toplamın üçe bölümüdür: `75 / 3`. | Sayılar `24, 25 ve 26`'dır. | `PARCA-2 = 48` |
| **T4** (`Birleştirme`) | `PUZZLE:S1:T4` | `T2`, `T3` | Sayısal | İpucu Günlüğündeki `PARCA-1` ile `PARCA-2` değerlerini toplayın ve sonucu `2` ile çarpın. | **`170`** | İpucu Günlüğündeki sayılar `37` ve `48`'dir. | `(37 + 48) × 2 = 85 × 2`. | `SIFRE-KURALI: Her harfi alfabede 1 geri al.` |
| **T5** (`Şifre Çözme`) | `PUZZLE:S1:T5` | `T4` | Kısa Metin / Şifre | Şifreli kelime: `GJOBM`. Günlükteki kurala göre her harfi İngiliz alfabesinde 1 geri kaydırın. | **`FINAL`** | İlk üç harf: `G → F, J → I, O → N`. | Çözülmüş kelime `'FIN'` ile başlar. | `TAMAMLANDI: Tüm istasyonlar çözüldü!` |

> Hiçbir QR istasyon kodu (`PUZZLE:S1:T1` .. `PUZZLE:S1:T5`) doğru cevabı içermez; `ScenarioBuilder` bu kuralı senaryo inşa edilirken otomatik olarak doğrular.

## 3. Örnek Puan Hesapları

Formül: `GörevPuanı = max(0, 100 - 10 * H - 5 * W)` (Bireysel proje azami puan: `5 × 100 = 500`)

- `H = 0, W = 0` → **`100`** puan
- `H = 1, W = 2` → `100 - 10 - 10 =` **`80`** puan
- `H = 1, W = 1` → `100 - 10 - 5 =` **`85`** puan
- `H = 2, W = 2` → `100 - 20 - 10 =` **`70`** puan
- `H = 2, W = 25` → `max(0, -45) =` **`0`** puan

## 4. Zorunlu Kabul Kontrolleri Raporu (Bireysel Proje: 1–6)

| # | Kabul Kontrolü | Doğrulayan Test | Durum |
| :-: | :--- | :--- | :-: |
| **1** | `T2` ve `T3` herhangi bir sırada tamamlanabilir; `T4`, ikisi de tamamlanana kadar kilitli kalır. | `TaskStateAndAcceptanceTest.acceptance1_t2ThenT3_keepsT4LockedUntilBothCompleted` & `acceptance1_t3ThenT2_worksInReverseOrder` | Geçti (JVM) |
| **2** | Yanlış cevaplar görevleri tamamlamaz; geçersiz kodlar ilerlemeyi değiştirmez. | `TaskStateAndAcceptanceTest.acceptance2_wrongAnswersDoNotCompleteAndInvalidCodesDoNotChangeProgress` | Geçti (JVM) |
| **3** | Aynı ipucunun yeniden açılması, cezasının tekrar uygulanmasına neden olmaz. | `TaskStateAndAcceptanceTest.acceptance3_reopeningSameHintDoesNotApplyExtraPenalty` | Geçti (JVM) |
| **4** | Tekrarlanan doğru cevaplar veya taramalar yeniden puan kazandırmaz. | `TaskStateAndAcceptanceTest.acceptance4_repeatedCorrectAnswersAndScansNeverAwardDuplicatePoints` | Geçti (JVM) |
| **5** | Uygulamanın yeniden başlatılması ilerlemeyi ve ipucu parçalarını geri yükler. | `SqlitePersistenceTest.acceptance5_appRestartRestoresProgressHintsCluesWrongAttemptsAndScore` | Derlendi (`androidTest` APK hazır; canlı emülatörde çalıştırılmaya hazır) |
| **6** | Yinelenen görev tanımlayıcıları, eksik önkoşul referansları ve önkoşul döngüleri reddedilir. | `ScenarioBuilderTest` (8 test: yinelenen görev/grup/çakışma ID, eksik önkoşul, self-cycle, 3'lü döngü, QR cevap sızıntısı) | Geçti (JVM) |

## 5. QR İstasyon Kartları

5 adet taranabilir QR kartı ve yazdırılabilir HTML sayfası `docs/qr_cards/` klasöründe yer alır:
- `T1_PUZZLE_S1_T1.png` (`PUZZLE:S1:T1`)
- `T2_PUZZLE_S1_T2.png` (`PUZZLE:S1:T2`)
- `T3_PUZZLE_S1_T3.png` (`PUZZLE:S1:T3`)
- `T4_PUZZLE_S1_T4.png` (`PUZZLE:S1:T4`)
- `T5_PUZZLE_S1_T5.png` (`PUZZLE:S1:T5`)
- `qr_cards.html` (yazdırma/ekran gösterimi için 5 kartlık görünüm)
