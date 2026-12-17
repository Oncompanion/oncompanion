// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.symptom

import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.symptom.SymptomType.APPETITE_LOSS
import com.github.se.oncompanion.model.symptom.SymptomType.BREATHLESSNESS
import com.github.se.oncompanion.model.symptom.SymptomType.FATIGUE
import com.github.se.oncompanion.model.symptom.SymptomType.FEVER
import com.github.se.oncompanion.model.symptom.SymptomType.HEADACHE
import com.github.se.oncompanion.model.symptom.SymptomType.NAUSEA
import com.github.se.oncompanion.model.symptom.SymptomType.PAIN
import com.github.se.oncompanion.model.symptom.SymptomType.SLEEP_PROBLEMS
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests of drafting a symptom entry from what the patient said, in English and French: the
 * symptoms, their strengths, and what is negated or over.
 */
class SpokenSymptomParserTest {

  private val today = LocalDate.of(2026, 10, 5)
  /** Monday 5 October 2026 at 14:00 in Zurich. */
  private val now = today.atTime(14, 0).atZone(ZoneId.of("Europe/Zurich"))
  private val yesterday = today.minusDays(1)

  /** What the parser should draft from [transcript]; the notes are always the transcript. */
  private data class Case(
      val transcript: String,
      val types: List<SymptomType> = emptyList(),
      val strengths: Map<SymptomType, Int> = emptyMap(),
      val date: LocalDate? = null,
      val time: LocalTime? = null,
  )

  private fun check(locale: Locale, cases: List<Case>, now: ZonedDateTime = this.now) {
    for (case in cases) {
      val expected = SymptomDraft(case.types, case.strengths, case.date, case.time, case.transcript)
      assertEquals(case.transcript, expected, parseSpokenSymptom(case.transcript, locale, now))
    }
  }

  @Test
  fun english_draftsWhatWasSaid_andLeavesTheRestEmpty() {
    check(
        Locale.ENGLISH,
        listOf(
            // Symptom words, synonyms and several symptoms at once
            Case(
                "i'm really tired about 7 out of 10 since this morning",
                listOf(FATIGUE),
                mapOf(FATIGUE to 7),
            ),
            Case("exhausted today no appetite", listOf(FATIGUE, APPETITE_LOSS)),
            Case("my head hurts and I have a fever", listOf(HEADACHE, FEVER)),
            Case("pain in my back eight out of ten", listOf(PAIN), mapOf(PAIN to 8)),
            Case("I'm not hungry", listOf(APPETITE_LOSS)),
            Case("I couldn't sleep last night", listOf(SLEEP_PROBLEMS)),
            Case("I feel sick 7/10", listOf(NAUSEA), mapOf(NAUSEA to 7)),
            Case("I felt tired, tired, so tired", listOf(FATIGUE)),
            // Negation, up to the end of the clause
            Case(
                "I felt nauseous two hours ago but no headache",
                listOf(NAUSEA),
                emptyMap(),
                today,
                at(12),
            ),
            Case("no nausea or headache just tired", listOf(FATIGUE)),
            Case("I don't feel tired"),
            Case("Not tired, nauseous.", listOf(NAUSEA)),
            Case("I don't know, I'm tired", listOf(FATIGUE)),
            // When it was felt
            Case("short of breath since yesterday", listOf(BREATHLESSNESS), emptyMap(), yesterday),
            Case("half an hour ago I threw up", listOf(NAUSEA), emptyMap(), today, at(13, 30)),
            Case("an hour ago", date = today, time = at(13)),
            Case("20 minutes ago", date = today, time = at(13, 40)),
            Case("twenty minutes ago", date = today, time = at(13, 40)),
            Case("twenty five minutes ago", date = today, time = at(13, 35)),
            Case("sixty minutes ago", date = today, time = at(13)),
            Case("seventy minutes ago", date = today, time = at(12, 50)),
            Case("eighty minutes ago", date = today, time = at(12, 40)),
            Case("ninety minutes ago", date = today, time = at(12, 30)),
            Case("90 minutes ago", date = today, time = at(12, 30)),
            Case("twenty five hours ago", date = yesterday, time = at(13)),
            Case("headache at eleven am", listOf(HEADACHE), time = at(11)),
            Case("at 0:30", time = at(0, 30)),
            Case("at 25:00"),
            Case("0 hours ago"),
            Case("headache at 9 am", listOf(HEADACHE), time = at(9)),
            Case("headache at 1:30 p.m.", listOf(HEADACHE), time = at(13, 30)),
            // "1.30" is a time, not a decimal
            Case("headache at 1.30 pm", listOf(HEADACHE), time = at(13, 30)),
            // Minutes said before the hour
            Case("headache at half past 9 am", listOf(HEADACHE), time = at(9, 30)),
            Case("headache at quarter past 1 pm", listOf(HEADACHE), time = at(13, 15)),
            Case("headache at quarter to 10 am", listOf(HEADACHE), time = at(9, 45)),
            Case("headache at ten past 9 am", listOf(HEADACHE), time = at(9, 10)),
            Case("headache at fifteen past 9 am", listOf(HEADACHE), time = at(9, 15)),
            Case("headache at 5 past 9 am", listOf(HEADACHE), time = at(9, 5)),
            Case("headache at 25 past 9 am", listOf(HEADACHE), time = at(9, 25)),
            Case("headache at twenty five past 9 am", listOf(HEADACHE), time = at(9, 25)),
            Case("headache at twenty to 10 am", listOf(HEADACHE), time = at(9, 40)),
            Case("headache at 25 to 10 am", listOf(HEADACHE), time = at(9, 35)),
            Case("headache just past 9 am", listOf(HEADACHE), time = at(9)),
            Case("headache at ten past 1 pm", listOf(HEADACHE), time = at(13, 10)),
            // Minutes said after the hour, in words, before "am" or "pm"
            Case("headache at nine fifteen am", listOf(HEADACHE), time = at(9, 15)),
            Case("headache at ten forty five am", listOf(HEADACHE), time = at(10, 45)),
            Case("headache at ten ten am", listOf(HEADACHE), time = at(10, 10)),
            // A time rather than a strength of 8 at 10 am
            Case("pain eight ten am", listOf(PAIN), time = at(8, 10)),
            Case(
                "headache yesterday at nine twenty five pm",
                listOf(HEADACHE),
                emptyMap(),
                yesterday,
                at(21, 25),
            ),
            // Without "am" or "pm", in digits or under 10, they could be two numbers
            Case("headache at nine fifteen", listOf(HEADACHE)),
            Case("nausea 6 10 am", listOf(NAUSEA)),
            Case("headache at 9 fifteen am", listOf(HEADACHE)),
            Case("headache at nine 15 am", listOf(HEADACHE)),
            Case("headache at nine five am", listOf(HEADACHE)),
            // "ten" takes no units: "ten five pm" is two numbers too
            Case("headache yesterday at ten five pm", listOf(HEADACHE), date = yesterday),
            Case("pain ten nine am yesterday", listOf(PAIN), date = yesterday),
            // "5 to 10 am" could also be from 5 to 10 am: not guessed
            Case("headache at 5 to 10 am", listOf(HEADACHE)),
            // 9 pm hasn't come yet, so only 9 in the morning is possible
            Case("headache at 9 o'clock", listOf(HEADACHE), time = at(9)),
            // Both 9:00 and 21:00 are possible yesterday: not guessed
            Case("yesterday at 9 o'clock", date = yesterday),
            // "this morning" or "tonight" says which one
            Case("headache tonight at 9 o'clock", listOf(HEADACHE)),
            Case("headache this morning at 1 o'clock", listOf(HEADACHE), time = at(1)),
            Case("headache this afternoon at 1 o'clock", listOf(HEADACHE), time = at(13)),
            // A bare number isn't a time, and a time that hasn't come yet is dropped
            Case("headache at 9", listOf(HEADACHE)),
            Case("headache at 3 pm", listOf(HEADACHE)),
            // A range of times could be either end: not guessed, but the day is still sure
            Case("nausea at 9 or 10 am", listOf(NAUSEA)),
            Case("nausea from 9 to 10 am", listOf(NAUSEA)),
            Case("nausea between 9 and 10 am", listOf(NAUSEA)),
            Case("nausea at 9 am or 10 am", listOf(NAUSEA)),
            Case("nausea from 9 till 10 am", listOf(NAUSEA)),
            Case("nausea from 9 until 10 am", listOf(NAUSEA)),
            Case("nausea at 9 am or 10", listOf(NAUSEA)),
            Case("nausea at 9 or half past 9 am", listOf(NAUSEA)),
            Case("nausea yesterday at 9 or 10 am", listOf(NAUSEA), date = yesterday),
            // A day that can't be placed: no time on today either
            Case("headache tomorrow at 9 am", listOf(HEADACHE)),
            Case("headache the day after tomorrow at 9 am", listOf(HEADACHE)),
            Case("headache Monday at 9 am", listOf(HEADACHE)),
            Case("headache next week", listOf(HEADACHE)),
            Case("headache yesterday at 9 am", listOf(HEADACHE), emptyMap(), yesterday, at(9)),
            Case("nausea an hour and a half ago", listOf(NAUSEA), emptyMap(), today, at(12, 30)),
            // Parts of an hour
            Case("a quarter of an hour ago", date = today, time = at(13, 45)),
            Case("3 quarters of an hour ago", date = today, time = at(13, 15)),
            Case("three quarters of an hour ago", date = today, time = at(13, 15)),
            Case("an hour and a quarter ago", date = today, time = at(12, 45)),
            Case("2 hours and three quarters ago", date = today, time = at(11, 15)),
            // Hours and minutes
            Case("2 hours 30 minutes ago", date = today, time = at(11, 30)),
            Case("an hour and 20 minutes ago", date = today, time = at(12, 40)),
            Case("1 hour and twenty five minutes ago", date = today, time = at(12, 35)),
            // A duration isn't a time of day
            Case("slept only 4 hours"),
            // Contradicting times or intensities: not guessed
            Case("yesterday, no, 2 hours ago"),
            Case("2 hours ago or 3 hours ago"),
            Case("nausea 2 or 3 hours ago", listOf(NAUSEA)),
            Case("nausea 2 to 3 hours ago", listOf(NAUSEA)),
            Case("nausea 2 hours or 3 hours ago", listOf(NAUSEA)),
            Case("nausea 2-3 hours ago", listOf(NAUSEA)),
            Case("nausea 2, or 3 hours ago", listOf(NAUSEA)),
            // Only a number can be the other end of a range
            Case(
                "headache 2 hours ago and nausea",
                listOf(HEADACHE, NAUSEA),
                date = today,
                time = at(12),
            ),
            Case("headache at 9 am and nausea", listOf(HEADACHE, NAUSEA), time = at(9)),
            // A comma isn't a join: the 8 is the duration, the 7 the strength
            Case(
                "headache 7 out of 10, 8 hours ago",
                listOf(HEADACHE),
                mapOf(HEADACHE to 7),
                today,
                at(6),
            ),
            // The 10 is the scale of the strength, not the other end of a range
            Case(
                "nausea 7 out of 10 2 hours ago",
                listOf(NAUSEA),
                mapOf(NAUSEA to 7),
                today,
                at(12),
            ),
            Case("yesterday or the day before yesterday"),
            Case("5 out of 10 then 7 out of 10"),
            // Only 1 to 10 is an intensity
            Case("11 out of 10"),
            Case("0 out of 10"),
            // Words that look like a symptom but aren't one
            Case("I'm not so tired"),
            Case("tired of waiting"),
            Case("sick and tired of this"),
            Case("pain free today"),
            Case("no appetite problems"),
            Case("the drain was drained"),
            // Difficulty eating isn't loss of appetite: it stays in the notes
            Case("I can't eat"),
            Case("feeling drained", listOf(FATIGUE)),
            Case("head ache", listOf(HEADACHE)),
            Case("I can't stop throwing up", listOf(NAUSEA)),
            Case("nothing hurts just tired", listOf(FATIGUE)),
            // Nothing understood
            Case("I don't feel great"),
            Case(""),
        ),
    )
  }

  @Test
  fun french_draftsWhatWasSaid_andLeavesTheRestEmpty() {
    check(
        Locale.FRENCH,
        listOf(
            Case(
                "je suis épuisé sept sur dix depuis ce matin",
                listOf(FATIGUE),
                mapOf(FATIGUE to 7),
            ),
            Case(
                "j'ai eu des nausées il y a deux heures, pas de mal de tête",
                listOf(NAUSEA),
                emptyMap(),
                today,
                at(12),
            ),
            Case("mal à la tête 8 sur 10", listOf(HEADACHE), mapOf(HEADACHE to 8)),
            Case("je n'ai pas faim", listOf(APPETITE_LOSS)),
            Case("je n'ai plus de fièvre mais j'ai mal au ventre", listOf(PAIN)),
            Case("j'ai mal dormi cette nuit", listOf(SLEEP_PROBLEMS)),
            Case("j'ai du mal à respirer", listOf(BREATHLESSNESS)),
            Case("Envie de vomir, 6/10.", listOf(NAUSEA), mapOf(NAUSEA to 6)),
            // "pain" is bread in French, and "pas mal" isn't pain
            Case("j'ai mangé du pain"),
            Case("je me sens pas mal"),
            // Words that look like a symptom but aren't one
            Case("on a mangé des crevettes"),
            Case("mon téléphone est à plat"),
            Case("le médicament est épuisé"),
            Case("j'ai plus d'énergie qu'avant"),
            Case("je suis mal à l'aise"),
            Case("j'ai du mal à la comprendre"),
            Case("j'ai un peu dormi"),
            Case("rien ne me fait mal"),
            Case("je suis crevée", listOf(FATIGUE)),
            Case("je n'ai plus d'énergie", listOf(FATIGUE)),
            Case("ça me fait mal à la tête", listOf(HEADACHE)),
            Case("mal de gorge", listOf(PAIN)),
            Case("je n'ai pas fermé l'œil", listOf(SLEEP_PROBLEMS)),
            // "pas mal de" means "quite a lot of", and "je ne sais pas" negates nothing
            Case("j'ai pas mal de fatigue", listOf(FATIGUE)),
            Case("je ne sais pas je suis fatiguée", listOf(FATIGUE)),
            // "plus" only negates after "ne": here it means "more"
            Case("encore plus fatiguée", listOf(FATIGUE)),
            // "il y a" without a duration is "there is"
            Case("il y a des nausées", listOf(NAUSEA)),
            // When it was felt
            Case("essoufflée depuis hier", listOf(BREATHLESSNESS), emptyMap(), yesterday),
            Case("avant-hier j'avais de la fièvre", listOf(FEVER), emptyMap(), today.minusDays(2)),
            Case("fatiguée il y a une demi-heure", listOf(FATIGUE), emptyMap(), today, at(13, 30)),
            Case("nausées il y a 3h", listOf(NAUSEA), emptyMap(), today, at(11)),
            Case("nausées à 9h", listOf(NAUSEA), time = at(9)),
            Case("nausées à 13h30", listOf(NAUSEA), time = at(13, 30)),
            // Minutes said after the hour
            Case("nausées à 9h et demie", listOf(NAUSEA), time = at(9, 30)),
            Case("nausées à 13 heures et quart", listOf(NAUSEA), time = at(13, 15)),
            Case("nausées à 10h moins le quart", listOf(NAUSEA), time = at(9, 45)),
            Case("nausées à 9h et trois quarts", listOf(NAUSEA), time = at(9, 45)),
            Case("nausées à 9h 30", listOf(NAUSEA), time = at(9, 30)),
            Case("nausées à 9 h 30", listOf(NAUSEA), time = at(9, 30)),
            Case("nausées à 9 heures 30", listOf(NAUSEA), time = at(9, 30)),
            Case("nausées à 9 heures trente", listOf(NAUSEA), time = at(9, 30)),
            Case("nausées à 9h 10", listOf(NAUSEA), time = at(9, 10)),
            Case("nausées à 9 heures 10", listOf(NAUSEA), time = at(9, 10)),
            Case("nausées à 9 heures dix", listOf(NAUSEA), time = at(9, 10)),
            Case("nausées à 9 heures cinq", listOf(NAUSEA), time = at(9, 5)),
            Case("nausées à 9 heures quinze", listOf(NAUSEA), time = at(9, 15)),
            Case("nausées à 10h moins 10", listOf(NAUSEA), time = at(9, 50)),
            Case("nausées à 10h moins dix", listOf(NAUSEA), time = at(9, 50)),
            Case("nausées à 10 heures moins 20", listOf(NAUSEA), time = at(9, 40)),
            // Minutes said in two words
            Case("nausées à 9h vingt-cinq", listOf(NAUSEA), time = at(9, 25)),
            Case("nausées à 9 heures dix-sept", listOf(NAUSEA), time = at(9, 17)),
            Case("nausées à 10h moins vingt-cinq", listOf(NAUSEA), time = at(9, 35)),
            Case("vomi à 9h vingt-cinq fois", listOf(NAUSEA), time = at(9)),
            Case("nausées à 9h vingt et une", listOf(NAUSEA), time = at(9, 21)),
            Case("nausées à 9h trente et une", listOf(NAUSEA), time = at(9, 31)),
            // Only a tens word in words takes units: these are minutes and a count
            Case("vomi à 9 heures quinze deux fois", listOf(NAUSEA), time = at(9, 15)),
            Case("vomi à 9h 20 deux fois", listOf(NAUSEA), time = at(9, 20)),
            Case("vomi à 9h vingt 2 fois", listOf(NAUSEA), time = at(9, 20)),
            // "un" or "une" after "et" can start what is said next
            Case(
                "nausées à 9h trente et une migraine",
                listOf(NAUSEA, HEADACHE),
                time = at(9, 30),
            ),
            Case("vomi à 9h trente et un comprimé", listOf(NAUSEA), time = at(9, 30)),
            Case(
                "nausées à 9h vingt et un peu de fièvre",
                listOf(NAUSEA, FEVER),
                time = at(9, 20),
            ),
            // "et" joins only "un(e)" or "onze", and only where the number can end
            Case("vomi à 9h trente et deux heures après de la fièvre", listOf(NAUSEA, FEVER)),
            Case("vomi à 9h trente et une heure après de la fièvre", listOf(NAUSEA, FEVER)),
            Case("vomi à 9h vingt et trois verres d'eau", listOf(NAUSEA), time = at(9, 20)),
            Case(
                "nausées à 9h trente et une grosse migraine",
                listOf(NAUSEA, HEADACHE),
                time = at(9, 30),
            ),
            Case("nausées à 9h vingt et une je crois", listOf(NAUSEA), time = at(9, 21)),
            // Not guessed when "une" could start what follows, even if it is the minutes
            Case(
                "nausées à 9h vingt et une avec de la fièvre",
                listOf(NAUSEA, FEVER),
                time = at(9, 20),
            ),
            Case("vomi à 9 heures vingt dix fois", listOf(NAUSEA), time = at(9, 20)),
            // "moins" without minutes after it says something else
            Case("nausées à 10h moins fortes", listOf(NAUSEA), time = at(10)),
            Case("nausées à 9h 30 du soir hier", listOf(NAUSEA), emptyMap(), yesterday, at(21, 30)),
            // A number after the hour that says something else isn't minutes
            Case(
                "mal à la tête à 9h 7 sur 10",
                listOf(HEADACHE),
                mapOf(HEADACHE to 7),
                time = at(9),
            ),
            // The comma alone stops the minutes: the case above, without one, tests the strength
            Case(
                "mal à la tête à 9h, 7 sur 10",
                listOf(HEADACHE),
                mapOf(HEADACHE to 7),
                time = at(9),
            ),
            Case("vomi à 9 heures 3 fois", listOf(NAUSEA), time = at(9)),
            Case("fièvre à 9h 38 degrés", listOf(FEVER), time = at(9)),
            Case("fièvre à 9h 38 de fièvre", listOf(FEVER), time = at(9)),
            Case("de la fièvre à 9h 38 de température", listOf(FEVER), time = at(9)),
            Case("nausées à 9h 2 comprimés", listOf(NAUSEA), time = at(9)),
            Case("nausées à 9 heures 10 heures", listOf(NAUSEA)),
            Case("nausées à 9h 75", listOf(NAUSEA), time = at(9)),
            Case(
                "nausées à 8h et demie du soir hier",
                listOf(NAUSEA),
                emptyMap(),
                yesterday,
                at(20, 30),
            ),
            // Only after "h" or "heures": "7 et demie" alone is no time
            Case("mal à la tête à 7 et demie", listOf(HEADACHE)),
            // 23:45 today hasn't come yet
            Case("nausées à 0h moins le quart", listOf(NAUSEA)),
            Case("nausées à 8 heures du soir hier", listOf(NAUSEA), emptyMap(), yesterday, at(20)),
            // Hours said in words
            Case("nausées hier à vingt-deux heures", listOf(NAUSEA), emptyMap(), yesterday, at(22)),
            Case("nausées hier à dix-sept heures", listOf(NAUSEA), emptyMap(), yesterday, at(17)),
            Case(
                "nausées hier à vingt et une heures trente",
                listOf(NAUSEA),
                emptyMap(),
                yesterday,
                at(21, 30),
            ),
            Case("nausées à onze heures et quart", listOf(NAUSEA), time = at(11, 15)),
            // A number needs "heures" to be a time, whatever its words
            Case("nausées hier à vingt-deux", listOf(NAUSEA), date = yesterday),
            Case("nausées à 15h", listOf(NAUSEA)),
            // A day that can't be placed: no time on today either
            Case("nausées demain à 9h", listOf(NAUSEA)),
            Case("nausées après-demain à 9h", listOf(NAUSEA)),
            Case("nausées lundi à 9h", listOf(NAUSEA)),
            Case("nausées la semaine dernière", listOf(NAUSEA)),
            Case("nausées hier à 9h", listOf(NAUSEA), emptyMap(), yesterday),
            // "ce soir" or "ce matin" says which 9h: the evening hasn't come yet at 14:00
            Case("nausées ce soir à 9h", listOf(NAUSEA)),
            Case("nausées ce matin à 1h", listOf(NAUSEA), time = at(1)),
            Case("nausées cet après-midi à 1h", listOf(NAUSEA), time = at(13)),
            // A range of times could be either end: not guessed, but the day is still sure
            Case("nausées de 9h à 10h", listOf(NAUSEA)),
            Case("nausées à 9h ou 10h", listOf(NAUSEA)),
            Case("nausées vers 9 ou 10 heures", listOf(NAUSEA)),
            Case("nausées de 9 à 10h", listOf(NAUSEA)),
            Case("nausées de 7 à 8 heures", listOf(NAUSEA)),
            Case("nausées de 9h jusqu'à 10h", listOf(NAUSEA)),
            Case("nausées de 9 jusqu'à 10h", listOf(NAUSEA)),
            Case("nausées à 9h, ou peut-être 10h", listOf(NAUSEA)),
            Case("nausées à 9h 30 ou 10h", listOf(NAUSEA)),
            Case("nausées entre 7 et 8 heures du matin", listOf(NAUSEA)),
            Case("nausées avant-hier de 9h à 10h", listOf(NAUSEA), date = today.minusDays(2)),
            // In words too
            Case("nausées hier de dix-sept à dix-huit heures", listOf(NAUSEA), date = yesterday),
            Case(
                "nausées hier de vingt et une à vingt-deux heures",
                listOf(NAUSEA),
                date = yesterday,
            ),
            Case("nausées hier à dix-sept heures ou dix-huit", listOf(NAUSEA), date = yesterday),
            // "à" before a time says the time, not a range from the strength
            Case(
                "mal à la tête 7 sur 10 à 10h",
                listOf(HEADACHE),
                mapOf(HEADACHE to 7),
                time = at(10),
            ),
            // A duration and an hour sound the same: a time needs "à", "vers" or "du matin"
            Case("j'ai dormi que 4 heures"),
            Case("j'ai dormi 4h"),
            Case("nausées depuis deux heures", listOf(NAUSEA)),
            Case("nausées pendant une heure", listOf(NAUSEA)),
            Case("j'ai vomi pendant 1h30", listOf(NAUSEA)),
            Case("nausées depuis 11h", listOf(NAUSEA)),
            Case("nausées vers 9h", listOf(NAUSEA), time = at(9)),
            Case("nausées à 9 heures", listOf(NAUSEA), time = at(9)),
            Case("nausées 8 heures du matin", listOf(NAUSEA), time = at(8)),
            Case("nausées il y a 1h30", listOf(NAUSEA), emptyMap(), today, at(12, 30)),
            Case(
                "nausées il y a une heure et demie",
                listOf(NAUSEA),
                emptyMap(),
                today,
                at(12, 30),
            ),
            Case("nausées il y a 2h et demie", listOf(NAUSEA), emptyMap(), today, at(11, 30)),
            // Parts of an hour
            Case("il y a une heure et quart", date = today, time = at(12, 45)),
            Case("il y a 1h et quart", date = today, time = at(12, 45)),
            Case("il y a une heure moins le quart", date = today, time = at(13, 15)),
            Case("il y a un quart d'heure", date = today, time = at(13, 45)),
            Case("il y a trois quarts d'heure", date = today, time = at(13, 15)),
            Case("il y a 3 quarts d'heure", date = today, time = at(13, 15)),
            Case("il y a 2h 30", date = today, time = at(11, 30)),
            Case("il y a 2 heures 30", date = today, time = at(11, 30)),
            Case("il y a 2 heures trente", date = today, time = at(11, 30)),
            Case("il y a vingt-cinq minutes", date = today, time = at(13, 35)),
            Case("il y a vingt et une minutes", date = today, time = at(13, 39)),
            Case("il y a soixante-dix minutes", date = today, time = at(12, 50)),
            Case("il y a soixante et onze minutes", date = today, time = at(12, 49)),
            Case("il y a soixante-dix-sept minutes", date = today, time = at(12, 43)),
            Case("il y a quatre-vingts minutes", date = today, time = at(12, 40)),
            Case("il y a quatre-vingt-dix minutes", date = today, time = at(12, 30)),
            Case("il y a septante minutes", date = today, time = at(12, 50)),
            Case("il y a huitante minutes", date = today, time = at(12, 40)),
            Case("il y a nonante minutes", date = today, time = at(12, 30)),
            Case("il y a dix-sept minutes", date = today, time = at(13, 43)),
            Case("il y a une heure quarante-cinq", date = today, time = at(12, 15)),
            Case("il y a 2 heures et 30 minutes", date = today, time = at(11, 30)),
            Case("il y a 1h 20 minutes", date = today, time = at(12, 40)),
            Case("il y a une heure et vingt minutes", date = today, time = at(12, 40)),
            Case("il y a 2h moins 10", date = today, time = at(12, 10)),
            Case("vomi il y a 2 heures 3 fois", listOf(NAUSEA), emptyMap(), today, at(12)),
            // A range of durations could be either end: not guessed
            Case("nausées il y a 2h ou 3h", listOf(NAUSEA)),
            Case("nausées il y a 2 ou 3 heures", listOf(NAUSEA)),
            Case("nausées il y a 2 à 3 heures", listOf(NAUSEA)),
            Case("nausées il y a 2 heures ou 3", listOf(NAUSEA)),
            Case("nausées il y a 2 heures ou 3, mal à la tête", listOf(NAUSEA, HEADACHE)),
            // Days ago aren't read, so neither are ranges of them
            Case("nausées il y a 3 jours", listOf(NAUSEA)),
            Case("nausées il y a 2 ou 3 jours", listOf(NAUSEA)),
            // A count after the join isn't the other end of a range
            Case("vomi il y a 2h et 3 fois", listOf(NAUSEA), emptyMap(), today, at(12)),
            Case("vomi à 9h et 3 fois", listOf(NAUSEA), time = at(9)),
            // Two times: not guessed
            Case("nausées à 8h, mal à la tête à 10h", listOf(NAUSEA, HEADACHE)),
            Case("nausées il y a 1h75", listOf(NAUSEA)),
            Case("4h de sommeil, je suis épuisée", listOf(FATIGUE)),
            // A transcript cut off before the duration
            Case("nausées il y a", listOf(NAUSEA)),
            Case("je ne me sens pas très bien"),
        ),
    )
  }

  @Test
  fun french_aRangeOfDurationsInWords_isNoTime_onceItsSecondEndHasCome() {
    // At 20:00, 18:00 has come: "à dix-huit heures" alone would be a time
    check(
        Locale.FRENCH,
        listOf(Case("nausées il y a dix-sept à dix-huit heures", listOf(NAUSEA))),
        now = today.atTime(20, 0).atZone(ZoneId.of("Europe/Zurich")),
    )
  }

  @Test
  fun eachSymptom_getsTheStrengthSaidForIt() {
    check(
        Locale.ENGLISH,
        listOf(
            // A number alone right after its symptom, or "N out of 10" before or after it
            Case("my nausea is about 6", listOf(NAUSEA), mapOf(NAUSEA to 6)),
            Case("nausea's around 5", listOf(NAUSEA), mapOf(NAUSEA to 5)),
            Case(
                "nausea 6 out of 10 and headache 3 out of 10",
                listOf(NAUSEA, HEADACHE),
                mapOf(NAUSEA to 6, HEADACHE to 3),
            ),
            Case(
                "nausea 6, headache 3",
                listOf(NAUSEA, HEADACHE),
                mapOf(NAUSEA to 6, HEADACHE to 3),
            ),
            Case("my pain is at a 7 and I'm tired", listOf(PAIN, FATIGUE), mapOf(PAIN to 7)),
            Case("7 out of 10 for the nausea", listOf(NAUSEA), mapOf(NAUSEA to 7)),
            Case(
                "headache this morning, 7 out of 10 for the nausea now",
                listOf(HEADACHE, NAUSEA),
                mapOf(NAUSEA to 7),
            ),
            Case("no nausea, headache 6 out of 10", listOf(HEADACHE), mapOf(HEADACHE to 6)),
            // One strength for symptoms said together, or two for one symptom: not guessed
            Case("nausea and headache, 6 out of 10", listOf(NAUSEA, HEADACHE)),
            Case("tired and nauseous 7", listOf(FATIGUE, NAUSEA)),
            Case("I feel tired and nauseous, 6 out of 10", listOf(FATIGUE, NAUSEA)),
            Case("nausea 6 out of 10 then nausea 8 out of 10", listOf(NAUSEA)),
            // Far from the last symptom, "N out of 10" may be for something not understood
            Case(
                "nausea this morning then I went for a long walk and now 7 out of 10",
                listOf(NAUSEA),
            ),
            Case("nausea is about 6 now okay", listOf(NAUSEA), mapOf(NAUSEA to 6)),
            Case(
                "I have a headache 7 I have pain in my back 4",
                listOf(HEADACHE, PAIN),
                mapOf(HEADACHE to 7, PAIN to 4),
            ),
            // A number alone that could be a time, a count or a temperature
            Case("headache 6 this morning", listOf(HEADACHE)),
            Case("headache at 6", listOf(HEADACHE)),
            Case("headache since 6", listOf(HEADACHE)),
            Case("I threw up 3 times", listOf(NAUSEA)),
            Case("I threw up 2 today", listOf(NAUSEA)),
            Case("fever 38", listOf(FEVER)),
            Case("nausea 2 hours ago", listOf(NAUSEA), emptyMap(), today, at(12)),
            // Words aren't turned into a number
            Case("a lot of pain", listOf(PAIN)),
            Case("a mild headache", listOf(HEADACHE)),
            // A decimal or a range isn't one strength: not rounded or picked
            Case("pain 7.5 out of 10", listOf(PAIN)),
            Case("pain 7 and a half out of 10", listOf(PAIN)),
            Case("headache 7 or 8 out of 10", listOf(HEADACHE)),
            Case("headache 7 to 8 out of 10", listOf(HEADACHE)),
            Case("headache 7-8/10", listOf(HEADACHE)),
            Case("headache between 7 and 8 out of 10", listOf(HEADACHE)),
            Case("headache 7 or 8", listOf(HEADACHE)),
            Case("headache 7 or maybe 8", listOf(HEADACHE)),
            Case("headache 7 out of 10 maybe 8", listOf(HEADACHE)),
            Case("headache 7 out of 10 or 8", listOf(HEADACHE)),
            Case("headache like a 7 or an 8", listOf(HEADACHE)),
            // The 3 is a count, not the other end of a range
            Case("nausea 7 out of 10 and 3 times", listOf(NAUSEA), mapOf(NAUSEA to 7)),
            Case("headache 7 or 8 out of 20", listOf(HEADACHE)),
            Case("headache 7 out of 20 or 8", listOf(HEADACHE)),
            Case("headache 7 or 8 on my scale", listOf(HEADACHE)),
            // A temperature with a decimal doesn't take the next symptom's strength
            Case("fever 38.5, headache 6", listOf(FEVER, HEADACHE), mapOf(HEADACHE to 6)),
            // A decimal duration isn't read either
            Case("nausea 1.5 hours ago", listOf(NAUSEA)),
        ),
    )
    check(
        Locale.FRENCH,
        listOf(
            Case("ma nausée est à 6", listOf(NAUSEA), mapOf(NAUSEA to 6)),
            Case(
                "nausée à 6 sur 10 et mal de tête à 3 sur 10",
                listOf(NAUSEA, HEADACHE),
                mapOf(NAUSEA to 6, HEADACHE to 3),
            ),
            Case("douleur de 7, fatigue 4", listOf(PAIN, FATIGUE), mapOf(PAIN to 7, FATIGUE to 4)),
            Case("6 sur 10 pour la nausée", listOf(NAUSEA), mapOf(NAUSEA to 6)),
            Case("nausées et maux de tête, 6 sur 10", listOf(NAUSEA, HEADACHE)),
            Case("je me sens fatiguée et nauséeuse, 6 sur 10", listOf(FATIGUE, NAUSEA)),
            // Heard on a phone: "la tête" alone isn't a symptom, so its "3 sur 10" isn't given to
            // the nausea said long before, which keeps its own 6; the headache said at the end
            // gets its 3
            Case(
                "j'ai la nausée à 6 sur 10 la tête à trois la tête à trois ça marche jamais la " +
                    "tête à 3 sur 10 c'est la folie franchement il est en train j'ai mal à la " +
                    "tête à trois voilà merci très bien",
                listOf(NAUSEA, HEADACHE),
                mapOf(NAUSEA to 6, HEADACHE to 3),
            ),
            // What people add after a strength doesn't make it a time or a count
            Case("j'ai mal à la tête à 6 ok voilà", listOf(HEADACHE), mapOf(HEADACHE to 6)),
            Case("nausée à 4 je pense", listOf(NAUSEA), mapOf(NAUSEA to 4)),
            // Two sentences, with or without the recognizer's punctuation, and where it hurts
            // between the pain and its strength
            Case(
                "j'ai mal à la tête à 10 j'ai mal au dos à 9",
                listOf(HEADACHE, PAIN),
                mapOf(HEADACHE to 10, PAIN to 9),
            ),
            Case(
                "J'ai mal à la tête à 10. J'ai mal au dos à 9.",
                listOf(HEADACHE, PAIN),
                mapOf(HEADACHE to 10, PAIN to 9),
            ),
            // "à 6 heures" and "à 6 ce matin" are times, not strengths
            Case("mal à la tête à 6 ce matin", listOf(HEADACHE)),
            Case("mal à la tête à 6 heures", listOf(HEADACHE), time = at(6)),
            Case("j'ai vomi 3 fois", listOf(NAUSEA)),
            Case("fièvre à 38", listOf(FEVER)),
            // 39 is a temperature, not the first end of a range of times
            Case("fièvre à 39 à 10h", listOf(FEVER), time = at(10)),
            Case("un peu nauséeuse", listOf(NAUSEA)),
            Case("douleur 7,5 sur 10", listOf(PAIN)),
            Case("douleur 7,5", listOf(PAIN)),
            Case("douleur sept et demi sur dix", listOf(PAIN)),
            Case("mal à la tête 7 ou 8 sur 10", listOf(HEADACHE)),
            Case("mal à la tête 7 ou 8", listOf(HEADACHE)),
            Case("mal à la tête 7 à 8 sur 10", listOf(HEADACHE)),
            Case("mal à la tête entre 7 et 8 sur 10", listOf(HEADACHE)),
            Case("mal à la tête 7 ou peut-être 8", listOf(HEADACHE)),
            Case("mal à la tête 7 sur 10 voire 8", listOf(HEADACHE)),
            Case("mal à la tête 7 sur 10 ou plutôt 8", listOf(HEADACHE)),
        ),
    )
  }

  @Test
  fun english_recognizesCommonWaysOfSayingASymptom() {
    check(
        Locale.ENGLISH,
        listOf(
            // The chip's own name
            Case("I have sleep problems", listOf(SLEEP_PROBLEMS)),
            Case("I can't fall asleep", listOf(SLEEP_PROBLEMS)),
            Case("I woke up several times", listOf(SLEEP_PROBLEMS)),
            Case("I struggle to breathe", listOf(BREATHLESSNESS)),
            Case("I'm struggling to breathe", listOf(BREATHLESSNESS)),
            // The recognizer can drop the final e of "breathe"
            Case("I can't breath", listOf(BREATHLESSNESS)),
            Case("breathing problems", listOf(BREATHLESSNESS)),
            Case("I feel achy", listOf(PAIN)),
            Case("I have a toothache", listOf(PAIN)),
            Case("earache", listOf(PAIN)),
            Case("cramps in my legs", listOf(PAIN)),
            Case("my head is pounding", listOf(HEADACHE)),
            Case("puking all morning", listOf(NAUSEA)),
            Case("zero energy", listOf(FATIGUE)),
            Case("my appetite is gone", listOf(APPETITE_LOSS)),
            // A word between the words of a phrase
            Case("I feel a bit sick", listOf(NAUSEA)),
            Case("I feel really sick", listOf(NAUSEA)),
            Case("I'm not very hungry", listOf(APPETITE_LOSS)),
            Case("I've lost all my appetite", listOf(APPETITE_LOSS)),
            Case("my head really hurts", listOf(HEADACHE)),
            Case("I can't really sleep", listOf(SLEEP_PROBLEMS)),
            // Not a symptom, or not this one
            Case("I didn't sleep badly"),
            Case("I didn't sleep too badly"),
            Case("I slept well"),
            Case("I feel sleepy"),
            Case("bad breath"),
            Case("I can breathe fine"),
        ),
    )
  }

  @Test
  fun french_recognizesCommonWaysOfSayingASymptom() {
    check(
        Locale.FRENCH,
        listOf(
            // The chip's name, as in English
            Case("j'ai des troubles du sommeil", listOf(SLEEP_PROBLEMS)),
            Case("j'ai des problèmes de sommeil", listOf(SLEEP_PROBLEMS)),
            Case("je n'arrive pas à m'endormir", listOf(SLEEP_PROBLEMS)),
            Case("j'ai du mal à m'endormir", listOf(SLEEP_PROBLEMS)),
            Case("réveillée plusieurs fois", listOf(SLEEP_PROBLEMS)),
            Case("j'ai pas assez dormi", listOf(SLEEP_PROBLEMS)),
            Case("j'étouffe", listOf(BREATHLESSNESS)),
            Case("j'ai des difficultés à respirer", listOf(BREATHLESSNESS)),
            Case("je suis à bout de souffle", listOf(BREATHLESSNESS)),
            Case("je n'ai aucune énergie", listOf(FATIGUE)),
            Case("je suis sans énergie", listOf(FATIGUE)),
            Case("j'ai des crampes", listOf(PAIN)),
            Case("j'ai des courbatures", listOf(PAIN)),
            Case("j'ai des haut-le-cœur", listOf(NAUSEA)),
            Case("j'ai perdu l'appétit", listOf(APPETITE_LOSS)),
            Case("j'ai plus envie de manger", listOf(APPETITE_LOSS)),
            Case("aucune envie de manger", listOf(APPETITE_LOSS)),
            // "j'ai mal" is pain, unless it starts a longer phrase
            Case("j'ai mal", listOf(PAIN)),
            Case("j'ai mal, 6 sur 10", listOf(PAIN), mapOf(PAIN to 6)),
            Case("j'ai très mal depuis hier", listOf(PAIN), emptyMap(), yesterday),
            Case("j'ai encore mal", listOf(PAIN)),
            Case("j'ai mal à la tête", listOf(HEADACHE)),
            Case("j'ai mal au cœur", listOf(NAUSEA)),
            Case("j'ai mal partout", listOf(PAIN)),
            Case("je n'ai plus mal"),
            // A word between the words of a phrase
            Case("je suis complètement crevée", listOf(FATIGUE)),
            Case("je suis un peu crevée", listOf(FATIGUE)),
            Case("j'ai pas très faim", listOf(APPETITE_LOSS)),
            Case("ça fait vraiment mal", listOf(PAIN)),
            // Not a symptom, or not this one
            Case("j'ai plus faim que d'habitude"),
            Case("j'ai sommeil"),
            Case("il fait étouffant"),
            Case("j'ai lessivé le sol"),
        ),
    )
  }

  @Test
  fun aSymptomNegatedOrSaidToBeOver_isNotDrafted() {
    check(
        Locale.ENGLISH,
        listOf(
            // A negation that reaches further than 3 words
            Case("I don't think I have a fever"),
            Case("I don't think so, I'm tired", listOf(FATIGUE)),
            // A negated list, with or without the recognizer's commas
            Case("no fever, nausea or pain"),
            Case("no fever nausea or pain"),
            Case("no fever, nausea or pain, just tired", listOf(FATIGUE)),
            // A comma before "or", and a symptom of several words in the list
            Case("no fever, nausea, or pain"),
            Case("no loss of appetite or nausea"),
            // A new clause isn't part of the list
            Case("no fever, but I have nausea", listOf(NAUSEA)),
            // Over
            Case("the nausea is gone"),
            Case("the pain's gone"),
            Case("the nausea really has gone"),
            Case("the nausea is completely gone, but I'm tired", listOf(FATIGUE)),
            Case("I had a headache this morning but it's gone now, I'm tired", listOf(FATIGUE)),
            // "are gone" is about all the symptoms said together, "is gone" only the last one
            Case("the nausea and pain are gone"),
            Case("the nausea is gone, but I still have pain", listOf(PAIN)),
            Case("I'm tired and the nausea is gone", listOf(FATIGUE)),
            // "are gone" says nothing of a symptom said as a state ("I'm tired") before the group
            Case("I'm tired and the nausea and pain are gone", listOf(FATIGUE)),
            Case("I feel really tired and the nausea and pain are gone", listOf(FATIGUE)),
            Case("I feel sick and the headache and pain are gone", listOf(NAUSEA)),
            // ...but the same symptom named in the group is said and over: not guessed
            Case("I feel sick and the nausea and pain are gone"),
            // ...but "went away" still ends a state said just before it
            Case("Feeling sick went away after lunch"),
            // "has gone" right after a symptom only
            Case("headache since my husband has gone", listOf(HEADACHE)),
            Case("pain since the nurses have gone", listOf(PAIN)),
        ),
    )
    check(
        Locale.FRENCH,
        listOf(
            // "vraiment" doesn't count in the negation's reach
            Case("je n'ai pas vraiment eu de fièvre"),
            Case("je pense pas que j'aie de la fièvre"),
            Case("pas de fièvre, de nausées ni de douleur"),
            Case("pas de fièvre, de nausées, ni de douleur"),
            Case("la nausée est passée"),
            Case("les nausées et les douleurs sont passées"),
            // "sont passées" says nothing of a symptom said as a state ("je suis fatiguée")...
            Case(
                "je suis fatiguée et les nausées et les douleurs sont passées",
                listOf(FATIGUE),
            ),
            Case(
                "je me sens très fatiguée et les nausées et les douleurs sont passées",
                listOf(FATIGUE),
            ),
            // ...but "la fatigue" is named, not a state: it is over with the others
            Case("la fatigue et les nausées sont passées"),
            Case("je me sens nauséeuse et les nausées et les douleurs sont passées"),
            Case("la fièvre est tombée, je suis fatiguée", listOf(FATIGUE)),
            Case("j'avais mal à la tête mais c'est passé"),
            Case("j'ai mal depuis que le médecin est passé", listOf(PAIN)),
        ),
    )
  }

  @Test
  fun anotherLanguage_isParsedAsEnglish() {
    check(Locale.GERMAN, listOf(Case("tired 4 out of 10", listOf(FATIGUE), mapOf(FATIGUE to 4))))
  }

  @Test
  fun notes_areTheTranscript_trimmedAndCutToTheLimit() {
    val long = "tired ".repeat(400)
    val cases =
        listOf(
            "  tired  " to "tired",
            long to long.trim().take(SymptomEntry.MAX_NOTES_LENGTH),
        )
    for ((transcript, notes) in cases) {
      assertEquals(notes, parseSpokenSymptom(transcript, Locale.ENGLISH, now).notes)
    }
  }

  private fun at(hour: Int, minute: Int = 0): LocalTime = LocalTime.of(hour, minute)
}
