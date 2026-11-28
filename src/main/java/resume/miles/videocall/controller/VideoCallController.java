package resume.miles.videocall.controller;

import io.agora.media.RtcTokenBuilder2;
import io.agora.media.RtcTokenBuilder2.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import resume.miles.doctorlist.repository.DoctorAppointmentRepository;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/videocall")
@CrossOrigin("*")
@RequiredArgsConstructor
public class VideoCallController {

    private final DoctorAppointmentRepository doctorAppointmentRepository;

    @Value("${agora.appId}")
    private String appId;

    @Value("${agora.appCertificate}")
    private String appCertificate;

    private static final int EXPIRATION_TIME_IN_SECONDS = 3600;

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

    @PostMapping("/attendance")
    public ResponseEntity<Map<String, Object>> recordAttendance(@RequestBody Map<String, Object> body) {
        try {
            Long appointmentId = Long.valueOf(String.valueOf(body.get("appointmentId")));
            boolean completed = Boolean.parseBoolean(String.valueOf(body.getOrDefault("completed", "false")));
            doctorAppointmentRepository.findById(appointmentId).ifPresent(appt -> {
                appt.setPatientJoined(1);
                if (appt.getPatientJoinedAt() == null) {
                    appt.setPatientJoinedAt(LocalDateTime.now());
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

    private void recordPatientJoinIfAppointment(String channelName) {
        try {
            if (channelName == null || !channelName.trim().matches("^\\d+$")) return;
            Long appointmentId = Long.parseLong(channelName.trim());
            doctorAppointmentRepository.findById(appointmentId).ifPresent(appt -> {
                appt.setPatientJoined(1);
                if (appt.getPatientJoinedAt() == null) {
                    appt.setPatientJoinedAt(LocalDateTime.now());
                }
                doctorAppointmentRepository.save(appt);
            });
        } catch (Exception ignored) {
        }
    }
}
