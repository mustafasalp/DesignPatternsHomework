package com.puzzlequest.domain.seed

import com.puzzlequest.domain.builder.ScenarioBuilder
import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.MultipleChoiceOption
import com.puzzlequest.domain.model.Scenario
import com.puzzlequest.domain.model.TaskDefinition

/**
 * Factory creating the default 5-station puzzle scenario (`S1`) using [ScenarioBuilder].
 *
 * Structure:
 * - Group G1 (Keşif Bölümü): T1, T2, T3  (T2 and T3 are independent siblings!)
 * - Group G2 (Final Bölümü): T4, T5
 *
 * Prerequisites (independent from group hierarchy):
 * - T1: none
 * - T2: T1
 * - T3: T1
 * - T4: T2 and T3
 * - T5: T4
 */
object DefaultScenarioFactory {
    const val SCENARIO_ID = "S1"

    fun createDefaultScenario(): Scenario {
        return ScenarioBuilder()
            .id(SCENARIO_ID)
            .title("Mantık İstasyonları")
            .description(
                "Beş istasyondaki QR kodlarını tarayın, bulmacaları çözün, " +
                    "ipucu günlüğünde topladığınız parçaları birleştirerek final şifresini açın."
            )
            .addGroup(id = "G1", name = "Keşif Bölümü") {
                addTask(
                    TaskDefinition(
                        id = "T1",
                        title = "Örüntü",
                        prompt = "2, 6, 12, 20, 30, ? dizisinde soru işareti yerine hangi sayı gelmelidir?",
                        stationCode = "PUZZLE:S1:T1",
                        answerType = AnswerType.MULTIPLE_CHOICE,
                        correctAnswer = "C",
                        options = listOf(
                            MultipleChoiceOption("A", "38"),
                            MultipleChoiceOption("B", "40"),
                            MultipleChoiceOption("C", "42"),
                            MultipleChoiceOption("D", "44")
                        ),
                        hints = listOf(
                            "Ardışık terimler arasındaki farklara bakın: +4, +6, +8, +10...",
                            "Bir sonraki artış +12 olacaktır: 30 + 12 = ?"
                        ),
                        clueTitle = "Yönlendirme Notu",
                        clueFragment = "T2 ve T3 açıldı. İkisinden alacağın kod parçalarını T4'te birleştireceksin.",
                        prerequisiteTaskIds = emptySet()
                    )
                )
                addTask(
                    TaskDefinition(
                        id = "T2",
                        title = "Akrostiş",
                        prompt = "Her kelimenin baş harfini sırayla birleştirin: Alfa, Logik, Fark, Adım",
                        stationCode = "PUZZLE:S1:T2",
                        answerType = AnswerType.SHORT_TEXT,
                        correctAnswer = "ALFA",
                        hints = listOf(
                            "Sadece her kelimenin ilk harfini yan yana yazın.",
                            "4 harfli kelime 'A' ile başlar ve 'A' ile biter."
                        ),
                        clueTitle = "PARCA-1",
                        clueFragment = "PARCA-1 = 37",
                        prerequisiteTaskIds = setOf("T1")
                    )
                )
                addTask(
                    TaskDefinition(
                        id = "T3",
                        title = "Denklem",
                        prompt = "Üç ardışık tam sayının toplamı 75 ise en büyük sayı kaçtır?",
                        stationCode = "PUZZLE:S1:T3",
                        answerType = AnswerType.NUMERIC,
                        correctAnswer = "26",
                        hints = listOf(
                            "Ortadaki sayı toplamın üçe bölümüdür: 75 / 3.",
                            "Sayılar 24, 25 ve 26'dır."
                        ),
                        clueTitle = "PARCA-2",
                        clueFragment = "PARCA-2 = 48",
                        prerequisiteTaskIds = setOf("T1")
                    )
                )
            }
            .addGroup(id = "G2", name = "Final Bölümü") {
                addTask(
                    TaskDefinition(
                        id = "T4",
                        title = "Birleştirme",
                        prompt = "İpucu Günlüğündeki PARCA-1 ile PARCA-2 değerlerini toplayın ve sonucu 2 ile çarpın.",
                        stationCode = "PUZZLE:S1:T4",
                        answerType = AnswerType.NUMERIC,
                        correctAnswer = "170",
                        hints = listOf(
                            "İpucu Günlüğündeki sayılar 37 ve 48'dir.",
                            "(37 + 48) × 2 = 85 × 2."
                        ),
                        clueTitle = "SIFRE-KURALI",
                        clueFragment = "SIFRE-KURALI: Her harfi alfabede 1 geri al.",
                        prerequisiteTaskIds = setOf("T2", "T3")
                    )
                )
                addTask(
                    TaskDefinition(
                        id = "T5",
                        title = "Şifre Çözme",
                        prompt = "Şifreli kelime: GJOBM. Günlükteki kurala göre her harfi İngiliz alfabesinde 1 geri kaydırarak şifreyi çözün.",
                        stationCode = "PUZZLE:S1:T5",
                        answerType = AnswerType.SHORT_TEXT,
                        correctAnswer = "FINAL",
                        hints = listOf(
                            "İlk üç harf: G → F, J → I, O → N.",
                            "Çözülmüş kelime 'FIN' ile başlar."
                        ),
                        clueTitle = "TAMAMLANDI",
                        clueFragment = "TAMAMLANDI: Tüm istasyonlar çözüldü!",
                        prerequisiteTaskIds = setOf("T4")
                    )
                )
            }
            .build()
    }
}
