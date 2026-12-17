// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.demo

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentReminder
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.tasks.await

/**
 * Puts the demo patient's account back as the BOTA demo starts: nobody in the circle, no invite
 * waiting (so [DemoBuild.INVITE_CODE] is free), only the seed data, and none of the circle's news
 * from before (see [DemoBuild.historyStart]). Demo build only.
 */
object DemoReset {
  /** Whether the phone has a working connection: the reset must reach the server, not the cache. */
  fun isOnline(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
  }

  /** Clears [uid]'s demo data on the server, then writes the seed again. Safe to run twice. */
  suspend fun resetPatient(context: Context, uid: String) {
    // From now on, the circle's news of the last run stays hidden on this phone
    DemoBuild.markReset(context, Instant.now())
    val db = FirebaseFirestore.getInstance()
    val user = db.collection("users").document(uid)
    // Removing a member also deletes their link to this circle, so their phone goes back to Join
    for (member in user.collection("circle").get(Source.SERVER).await()) {
      db.batch()
          .delete(member.reference)
          .delete(db.collection("users").document(member.id).collection("patients").document(uid))
          .commit()
          .await()
    }
    for (invite in
        db.collection("invites").whereEqualTo("ownerUid", uid).get(Source.SERVER).await()) {
      invite.reference.delete().await()
    }
    for (name in listOf("symptoms", "appointments", "prescriptions", "takenDoses")) {
      for (doc in user.collection(name).get(Source.SERVER).await()) doc.reference.delete().await()
    }
    // News of the last run (e.g. "Antoine added an appointment") would show on the Overview
    for (doc in user.collection("notifications").get(Source.SERVER).await()) {
      if (doc.getBoolean("seen") != true) doc.reference.update("seen", true).await()
    }
    seed(uid)
  }

  /** A past appointment, seven symptoms since, and a medication with doses due today. */
  private suspend fun seed(uid: String) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    fun at(daysAgo: Long, hour: Int) =
        today.minusDays(daysAgo).atTime(hour, 0).atZone(zone).toInstant()

    AppointmentRepositoryProvider.repository.addAppointment(
        uid,
        Appointment(
            title = "Oncology consultation",
            scheduledAt = at(14, 10),
            type = AppointmentType.CONSULTATION,
            location = "HUG",
            reminder = AppointmentReminder.NONE,
        ),
    )
    val symptoms = SymptomRepositoryProvider.repository
    for ((type, strength, daysAgo, note) in
        listOf(
            Seed(SymptomType.FATIGUE, 6, 10, "Tired after treatment"),
            Seed(SymptomType.NAUSEA, 4, 6, "Mostly in the morning"),
            Seed(SymptomType.HEADACHE, 5, 8, "Behind the eyes"),
            Seed(SymptomType.SLEEP_PROBLEMS, 6, 4, "Woke up twice in the night"),
            Seed(SymptomType.APPETITE_LOSS, 4, 3, "Skipped lunch"),
            Seed(SymptomType.PAIN, 3, 2, "Lower back"),
            Seed(SymptomType.FATIGUE, 7, 1, "Hard to get up"),
        )) {
      symptoms.addSymptom(
          uid,
          SymptomEntry(
              types = listOf(type),
              occurredAt = at(daysAgo, 9),
              strengths = mapOf(type to strength),
              notes = note,
          ),
      )
    }
    val medications = MedicationRepositoryProvider.repository
    val prescriptionId = DemoBuild.SEED_PRESCRIPTION_ID
    val start = today.minusDays(14)
    medications.addPrescription(
        uid,
        Prescription(
            id = prescriptionId,
            prescribedOn = start,
            medications =
                listOf(
                    Medication(
                        id = medications.newId(),
                        prescriptionId = prescriptionId,
                        name = "Paracetamol",
                        dosage = "500 mg",
                        frequency = "Twice a day",
                        startDate = start,
                        reminderTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                    )
                ),
        ),
    )
  }

  private data class Seed(
      val type: SymptomType,
      val strength: Int,
      val daysAgo: Long,
      val note: String,
  )
}
