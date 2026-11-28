package resume.miles.videocall.controller;

import io.agora.media.RtcTokenBuilder2;
import io.agora.media.RtcTokenBuilder2.Role;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import resume.miles.config.firebase.FcmService;
import resume.miles.doctorlist.entity.DoctorAppointmentEntity;
import resume.miles.doctorlist.repository.DoctorAppointmentRepository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/videocall")
@CrossOrigin("*")
@RequiredArgsConstructor
@Slf4j
public class VideoCallController {

    private final DoctorAppointmentRepository doctorAppointmentRepository;
    private final JdbcTemplate jdbcTemplate;
    private final FcmService fcmService;

    @Value("${agora.appId}")
    private String appId;

    @Value("${agora.appCertificate}")
    private String appCertificate;

    private static final int EXPIRATION_TIME_IN_SECONDS = 3600;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private final Map<Long, Long> readyPingCooldownMap = new ConcurrentHashMap<>();

    @GetMapping("/token")
    public ResponseEntity<Map<String, String>> getToken(
            @RequestParam("channelName") String channelName,
            @RequestParam(value = "uid", defaultValue = "0") int uid) {

        recordPatientJoinIfAppointment(channelName);

        RtcTokenBuilder2 tokenBuilder = new RtcTokenBuilder2();
        int timestamp = (int) (System.currentTimeMillis() / 1000 + EXPIRATION_TIME_IN_SECONDS);

        String token = tokenBuilder.buildTokenWithUid(
                appId,
                appCertificate,
                channelName,
                uid,
                Role.ROLE_PUBLISHER,
                timestamp,
                timestamp
        );

        Map<String, String> response = new HashMap<>();
        response.put("token", token);
        response.put("channelName", channelName);
        response.put("uid", String.valueOf(uid));

        return ResponseEntity.ok(response);
    }

    /**
     * Lightweight Patient Online Presence Heartbeat:
     * Since only the Doctor can initiate calls, this tracks when the Patient is online in the app
     * during their scheduled slot window and returns any missed call attempts made by the Doctor.
     */
    @PostMapping("/patient-presence")
    public ResponseEntity<Map<String, Object>> recordPatientPresence(@RequestBody Map<String, Object> body) {
        try {
            Long appointmentId = body.get("appointmentId") != null && !String.valueOf(body.get("appointmentId")).isBlank()
                    ? Long.valueOf(String.valueOf(body.get("appointmentId")))
                    : null;
            Long userId = body.get("userId") != null && !String.valueOf(body.get("userId")).isBlank()
                    ? Long.valueOf(String.valueOf(body.get("userId")))
                    : null;

            LocalDateTime nowIst = LocalDateTime.now(IST);
            LocalDate todayIst = nowIst.toLocalDate();

            if (appointmentId != null) {
                Map<String, Object> info = markSingleAppointmentPresence(appointmentId, nowIst);
                return ResponseEntity.ok(info);
            }

            if (userId != null) {
                List<Map<String, Object>> todayAppts = jdbcTemplate.queryForList(
                        "SELECT id, date, timeonly FROM doctor_appointments WHERE user_id = ? AND date = ? AND status = 1",
                        userId, java.sql.Date.valueOf(todayIst)
                );
                for (Map<String, Object> row : todayAppts) {
                    Long apptId = ((Number) row.get("id")).longValue();
                    Object timeObj = row.get("timeonly");
                    if (timeObj != null) {
                        LocalTime t = LocalTime.parse(String.valueOf(timeObj));
                        LocalDateTime slotStart = LocalDateTime.of(todayIst, t);
                        if (!nowIst.isBefore(slotStart.minusMinutes(20)) && !nowIst.isAfter(slotStart.plusMinutes(65))) {
                            markSingleAppointmentPresence(apptId, nowIst);
                        }
                    }
                }
            }

            return ResponseEntity.ok(Map.of("status", true, "statusCode", 200));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("status", false, "message", e.getMessage()));
        }
    }

    /**
     * Allows a Patient who came online (or missed the Doctor's earlier ring attempts)
     * to send a 1-tap notification to the Doctor ("I'm Online & Ready for Call") without violating
     * the Doctor-only outgoing call rule.
     */
    @PostMapping("/notify-doctor-ready")
    public ResponseEntity<Map<String, Object>> notifyDoctorPatientReady(@RequestBody Map<String, Object> body) {
        try {
            Long appointmentId = Long.valueOf(String.valueOf(body.get("appointmentId")));
            long nowMs = System.currentTimeMillis();
            Long lastPingMs = readyPingCooldownMap.get(appointmentId);
            if (lastPingMs != null && (nowMs - lastPingMs) < 45_000L) {
                return ResponseEntity.ok(Map.of(
                        "status", true,
                        "alreadyNotified", true,
                        "message", "Doctor was just notified. Please stay on the app to receive the call."
                ));
            }
            readyPingCooldownMap.put(appointmentId, nowMs);

            LocalDateTime nowIst = LocalDateTime.now(IST);
            markSingleAppointmentPresence(appointmentId, nowIst);

            jdbcTemplate.update(
                    "UPDATE doctor_appointments SET patient_ready_pings = COALESCE(patient_ready_pings, 0) + 1 WHERE id = ?",
                    appointmentId
            );

            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT
                        a.time_slot,
                        a.date,
                        a.timeonly,
                        u.f_name AS user_fname,
                        u.l_name AS user_lname,
                        d.f_name AS doc_fname,
                        d.l_name AS doc_lname,
                        d.fcm_token AS doc_fcm
                    FROM doctor_appointments a
                    LEFT JOIN users u ON u.id = a.user_id
                    LEFT JOIN doctors d ON d.id = a.doctor_id
                    WHERE a.id = ?
                    """, appointmentId);

            if (rows.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("status", false, "message", "Appointment not found"));
            }

            Map<String, Object> info = rows.get(0);
            String patientName = ((info.get("user_fname") != null ? String.valueOf(info.get("user_fname")).trim() : "")
                    + " " + (info.get("user_lname") != null ? String.valueOf(info.get("user_lname")).trim() : "")).trim();
            if (patientName.isEmpty()) patientName = "Your patient";
            String slotLabel = info.get("time_slot") != null ? String.valueOf(info.get("time_slot")) : "scheduled slot";

            insertCallEvent(appointmentId, "PATIENT", "PATIENT_READY_PING", null,
                    patientName + " notified doctor: Online & ready to receive call", nowIst);

            String docFcm = info.get("doc_fcm") != null ? String.valueOf(info.get("doc_fcm")).trim() : "";
            if (!docFcm.isEmpty()) {
                fcmService.sendPushNotification(
                        docFcm,
                        "Patient Online & Ready • " + patientName,
                        patientName + " (" + slotLabel + ") is online now and waiting for your call."
                );
            }

            return ResponseEntity.ok(Map.of(
                    "status", true,
                    "statusCode", 200,
                    "message", "Doctor has been notified that you are online and ready!"
            ));
        } catch (Exception e) {
            log.warn("notify-doctor-ready error: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("status", false, "message", e.getMessage()));
        }
    }

    @PostMapping("/attendance")
    public ResponseEntity<Map<String, Object>> recordAttendance(@RequestBody Map<String, Object> body) {
        try {
            Long appointmentId = Long.valueOf(String.valueOf(body.get("appointmentId")));
            String eventType = body.get("eventType") != null ? String.valueOf(body.get("eventType")).trim().toUpperCase() : "";
            boolean completed = Boolean.parseBoolean(String.valueOf(body.getOrDefault("completed", "false")));
            int talkedSeconds = parsePositiveInt(body.get("talkedSeconds"));
            String endReason = body.get("endReason") != null ? String.valueOf(body.get("endReason")).trim().toUpperCase() : "";

            LocalDateTime nowIst = LocalDateTime.now(IST);

            if ("PATIENT_DECLINED".equals(eventType)) {
                jdbcTemplate.update(
                        "UPDATE doctor_appointments SET patient_online = 1, patient_last_online_at = ?, patient_declined_count = COALESCE(patient_declined_count, 0) + 1, last_end_reason = 'PATIENT_DECLINED', last_ended_by = 'PATIENT' WHERE id = ?",
                        Timestamp.valueOf(nowIst), appointmentId
                );
                insertCallEvent(appointmentId, "PATIENT", "PATIENT_DECLINED", 0,
                        "Patient declined incoming call", nowIst);
                return ResponseEntity.ok(Map.of("status", true, "statusCode", 200));
            }

            if ("PATIENT_ACCEPTED".equals(eventType)) {
                jdbcTemplate.update(
                        "UPDATE doctor_appointments SET patient_joined = 1, patient_online = 1, patient_joined_at = COALESCE(patient_joined_at, ?), patient_last_online_at = ? WHERE id = ?",
                        Timestamp.valueOf(nowIst), Timestamp.valueOf(nowIst), appointmentId
                );
                insertCallEvent(appointmentId, "PATIENT", "PATIENT_ACCEPTED", null,
                        "Patient accepted incoming call", nowIst);
                return ResponseEntity.ok(Map.of("status", true, "statusCode", 200));
            }

            if ("CALL_ENDED".equals(eventType) || !endReason.isEmpty()) {
                if ("PATIENT_ENDED".equals(endReason)) {
                    jdbcTemplate.update(
                            "UPDATE doctor_appointments SET last_end_reason = 'PATIENT_ENDED', last_ended_by = 'PATIENT', is_complete = CASE WHEN ? THEN 1 ELSE is_complete END WHERE id = ?",
                            (completed || talkedSeconds >= 15), appointmentId
                    );
                    insertCallEvent(appointmentId, "PATIENT", "PATIENT_ENDED", talkedSeconds,
                            "Patient ended the call after " + formatDuration(talkedSeconds), nowIst);
                } else if ("AUTO_COMPLETED".equals(endReason)) {
                    jdbcTemplate.update(
                            "UPDATE doctor_appointments SET is_complete = 1, last_end_reason = 'AUTO_COMPLETED', last_ended_by = 'SYSTEM' WHERE id = ?",
                            appointmentId
                    );
                }
                return ResponseEntity.ok(Map.of("status", true, "statusCode", 200));
            }

            // Legacy fallback
            doctorAppointmentRepository.findById(appointmentId).ifPresent(appt -> {
                appt.setPatientJoined(1);
                if (appt.getPatientJoinedAt() == null) {
                    appt.setPatientJoinedAt(nowIst);
                }
                if (completed && appt.getDoctorJoined() != null && appt.getDoctorJoined() == 1) {
                    appt.setIsComplete(1);
                }
                doctorAppointmentRepository.save(appt);
            });
            return ResponseEntity.ok(Map.of("status", true, "statusCode", 200));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("status", false, "message", e.getMessage()));
        }
    }

    private Map<String, Object> markSingleAppointmentPresence(Long appointmentId, LocalDateTime nowIst) {
        Map<String, Object> result = new HashMap<>();
        result.put("status", true);
        result.put("statusCode", 200);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT date, timeonly, COALESCE(patient_online, 0) AS was_online, COALESCE(doctor_call_attempts, 0) AS doc_attempts, doctor_last_call_at, COALESCE(total_talk_seconds, 0) AS talk_sec, is_complete FROM doctor_appointments WHERE id = ?",
                appointmentId
        );
        if (rows.isEmpty()) return result;

        Map<String, Object> row = rows.get(0);
        int wasOnline = ((Number) row.get("was_online")).intValue();
        int docAttempts = ((Number) row.get("doc_attempts")).intValue();

        boolean withinSlotDay = true;
        int lateMins = 0;
        if (row.get("date") != null && row.get("timeonly") != null) {
            LocalDate apptDate = ((java.sql.Date) row.get("date")).toLocalDate();
            LocalTime apptTime = LocalTime.parse(String.valueOf(row.get("timeonly")));
            LocalDateTime slotStart = LocalDateTime.of(apptDate, apptTime);
            withinSlotDay = !nowIst.isBefore(slotStart.minusMinutes(30)) && !nowIst.isAfter(slotStart.plusMinutes(90));
            long diff = Duration.between(slotStart, nowIst).toMinutes();
            if (diff > 0 && diff <= 120) lateMins = (int) diff;
        }

        if (withinSlotDay) {
            jdbcTemplate.update(
                    "UPDATE doctor_appointments SET patient_online = 1, patient_first_online_at = COALESCE(patient_first_online_at, ?), patient_last_online_at = ? WHERE id = ?",
                    Timestamp.valueOf(nowIst), Timestamp.valueOf(nowIst), appointmentId
            );
            if (wasOnline == 0) {
                String note = lateMins > 2
                        ? ("Patient came online (" + lateMins + "m after slot start)")
                        : "Patient is online & waiting in app";
                insertCallEvent(appointmentId, "PATIENT", "PATIENT_ONLINE", null, note, nowIst);
            }
        }

        result.put("doctorCallAttempts", docAttempts);
        result.put("doctorLastCallAt", row.get("doctor_last_call_at") != null ? String.valueOf(row.get("doctor_last_call_at")) : null);
        result.put("totalTalkSeconds", ((Number) row.get("talk_sec")).intValue());
        result.put("isComplete", row.get("is_complete") != null && ((Number) row.get("is_complete")).intValue() == 1);
        result.put("withinActiveWindow", withinSlotDay);
        return result;
    }

    private void recordPatientJoinIfAppointment(String channelName) {
        try {
            if (channelName == null || !channelName.trim().matches("^\\d+$")) return;
            Long appointmentId = Long.parseLong(channelName.trim());
            LocalDateTime nowIst = LocalDateTime.now(IST);
            jdbcTemplate.update(
                    "UPDATE doctor_appointments SET patient_joined = 1, patient_online = 1, patient_joined_at = COALESCE(patient_joined_at, ?), patient_last_online_at = ? WHERE id = ?",
                    Timestamp.valueOf(nowIst), Timestamp.valueOf(nowIst), appointmentId
            );
        } catch (Exception ignored) {
        }
    }

    private void insertCallEvent(Long appointmentId, String actor, String eventType, Integer durationSec, String note, LocalDateTime nowIst) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO appointment_call_events (appointment_id, actor, event_type, duration_seconds, note, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                    appointmentId, actor, eventType, durationSec, note, Timestamp.valueOf(nowIst)
            );
        } catch (Exception e) {
            log.warn("Could not insert patient call event for appt {}: {}", appointmentId, e.getMessage());
        }
    }

    private int parsePositiveInt(Object val) {
        if (val == null) return 0;
        try {
            return Math.max(0, (int) Math.round(Double.parseDouble(String.valueOf(val))));
        } catch (Exception e) {
            return 0;
        }
    }

    private String formatDuration(int sec) {
        if (sec <= 0) return "0s";
        int m = sec / 60;
        int s = sec % 60;
        return m > 0 ? (m + "m " + s + "s") : (s + "s");
    }
}
