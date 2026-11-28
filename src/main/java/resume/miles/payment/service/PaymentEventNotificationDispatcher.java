package resume.miles.payment.service;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import resume.miles.config.firebase.FcmService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Watches transaction_history for newly issued Customer Refunds and newly completed Doctor Settlements,
 * and dispatches dynamic notifications via:
 * 1) Mobile App Push Notification (Firebase FCM)
 * 2) Styled Dynamic HTML Email (SMTP)
 * 3) Dynamic Transactional SMS via MSG91 (when msg.refund.template-id / msg.settlement.template-id is configured)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentEventNotificationDispatcher {

    private final JdbcTemplate jdbcTemplate;
    private final FcmService fcmService;
    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String senderEmail;

    @Value("${msg.otp.auth-key:}")
    private String msg91AuthKey;

    @Value("${msg.refund.template-id:}")
    private String msg91RefundTemplateId;

    @Value("${msg.settlement.template-id:}")
    private String msg91SettlementTemplateId;

    @Scheduled(fixedDelay = 6000, initialDelay = 8000)
    public void pollAndDispatchNotifications() {
        dispatchPendingRefundNotifications();
        dispatchPendingDoctorSettlementNotifications();
    }

    private void dispatchPendingRefundNotifications() {
        try {
            String sql = """
                    SELECT
                        t.id AS tx_id,
                        t.transaction_price,
                        t.refund_amount,
                        t.refund_id,
                        t.refund_reason,
                        t.transaction_code,
                        a.date AS appt_date,
                        a.time_slot AS appt_slot,
                        u.f_name AS user_fname,
                        u.l_name AS user_lname,
                        u.email AS user_email,
                        u.mobile AS user_mobile,
                        u.fcm_token AS user_fcm,
                        d.f_name AS doc_fname,
                        d.l_name AS doc_lname
                    FROM transaction_history t
                    LEFT JOIN doctor_appointments a ON a.id = t.appointment_id
                    LEFT JOIN users u ON u.id = a.user_id
                    LEFT JOIN doctors d ON d.id = a.doctor_id
                    WHERE t.transaction_status = 'REFUNDED'
                      AND COALESCE(t.user_refund_notified, 0) = 0
                    LIMIT 20
                    """;

            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
            for (Map<String, Object> row : rows) {
                Long txId = ((Number) row.get("tx_id")).longValue();
                // Mark notified first to prevent duplicate sends
                int updated = jdbcTemplate.update(
                        "UPDATE transaction_history SET user_refund_notified = 1 WHERE id = ? AND COALESCE(user_refund_notified, 0) = 0",
                        txId
                );
                if (updated == 0) continue;

                String userName = joinName(row.get("user_fname"), row.get("user_lname"), "Customer");
                String docName = "Dr. " + joinName(row.get("doc_fname"), row.get("doc_lname"), "Expert");
                BigDecimal amount = toDecimal(row.get("refund_amount") != null ? row.get("refund_amount") : row.get("transaction_price"));
                String amountStr = "₹" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
                String rawRfd = row.get("refund_id") != null ? String.valueOf(row.get("refund_id")).trim() : String.valueOf(row.get("transaction_code")).trim();
                String refundRef = rawRfd.startsWith("RFND_")
                        ? ("GMRFD" + rawRfd.substring("RFND_".length()))
                        : rawRfd;
                String reason = row.get("refund_reason") != null && !String.valueOf(row.get("refund_reason")).isBlank()
                        ? String.valueOf(row.get("refund_reason")).trim()
                        : "Consultation cancelled / unfulfilled";
                String apptSchedule = (row.get("appt_date") != null ? row.get("appt_date").toString() : "")
                        + (row.get("appt_slot") != null ? " (" + row.get("appt_slot") + ")" : "");

                // 1. Dynamic App Push Notification to User (includes Admin's dynamic reason text)
                String userFcm = asString(row.get("user_fcm"));
                if (!userFcm.isBlank()) {
                    String title = "Refund Initiated • " + amountStr;
                    String body = "Dear " + userName + ", your refund of " + amountStr + " for your consultation with "
                            + docName + " has been initiated to your original payment account. Reason: " + reason
                            + " | Ref: " + refundRef;
                    fcmService.sendPushNotification(userFcm, title, body);
                }

                // 2. Dynamic MSG91 SMS to User's Mobile Number (if DLT template configured)
                String userMobile = asString(row.get("user_mobile"));
                if (!userMobile.isBlank()) {
                    sendMsg91FlowSms(
                            msg91RefundTemplateId,
                            userMobile,
                            Map.of(
                                    "var1", userName,
                                    "var2", amount.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                                    "var3", docName,
                                    "var4", refundRef,
                                    "var5", reason
                            )
                    );
                }

                // 3. Dynamic Styled HTML Email to User
                String userEmail = asString(row.get("user_email"));
                if (!userEmail.isBlank() && userEmail.contains("@")) {
                    sendRefundHtmlEmail(userEmail, userName, docName, apptSchedule, amountStr, refundRef, reason);
                }

                log.info("Dispatched dynamic refund notification to user '{}' (mobile={}) for txId={}", userName, userMobile, txId);
            }
        } catch (Exception e) {
            log.warn("Error dispatching refund notifications: {}", e.getMessage());
        }
    }

    private void dispatchPendingDoctorSettlementNotifications() {
        try {
            String sql = """
                    SELECT
                        t.id AS tx_id,
                        t.transaction_price,
                        t.commission_percentage,
                        t.commission_amount,
                        t.doctor_payable_amount,
                        t.settlement_mode,
                        t.settlement_destination,
                        t.settlement_utr,
                        a.doctor_id,
                        a.date AS appt_date,
                        u.f_name AS user_fname,
                        u.l_name AS user_lname,
                        d.f_name AS doc_fname,
                        d.l_name AS doc_lname,
                        d.email AS doc_email,
                        d.mobile AS doc_mobile,
                        d.fcm_token AS doc_fcm
                    FROM transaction_history t
                    JOIN doctor_appointments a ON a.id = t.appointment_id
                    LEFT JOIN users u ON u.id = a.user_id
                    JOIN doctors d ON d.id = a.doctor_id
                    WHERE t.transaction_status = 'SUCCESS'
                      AND t.is_paid = 1
                      AND COALESCE(t.doctor_settle_notified, 0) = 0
                    LIMIT 50
                    """;

            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
            if (rows.isEmpty()) return;

            // Group by doctor_id + settlement_utr so batch settlements send ONE combined summary to the doctor!
            Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
            for (Map<String, Object> r : rows) {
                String key = r.get("doctor_id") + "::" + (r.get("settlement_utr") != null ? r.get("settlement_utr") : "SETTLE");
                grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
            }

            for (List<Map<String, Object>> group : grouped.values()) {
                List<Long> claimedIds = new ArrayList<>();
                Set<String> patientNamesSet = new LinkedHashSet<>();
                String firstPatientName = "Patient";
                BigDecimal totalGross = BigDecimal.ZERO;
                BigDecimal totalComm = BigDecimal.ZERO;
                BigDecimal totalNet = BigDecimal.ZERO;

                for (Map<String, Object> r : group) {
                    Long txId = ((Number) r.get("tx_id")).longValue();
                    int updated = jdbcTemplate.update(
                            "UPDATE transaction_history SET doctor_settle_notified = 1 WHERE id = ? AND COALESCE(doctor_settle_notified, 0) = 0",
                            txId
                    );
                    if (updated > 0) {
                        claimedIds.add(txId);
                        String pName = joinName(r.get("user_fname"), r.get("user_lname"), "Patient");
                        if (claimedIds.size() == 1) {
                            firstPatientName = pName;
                        }
                        if (!"Patient".equals(pName)) {
                            patientNamesSet.add(pName);
                        }
                        BigDecimal gross = toDecimal(r.get("transaction_price"));
                        BigDecimal comm = toDecimal(r.get("commission_amount"));
                        BigDecimal net = r.get("doctor_payable_amount") != null
                                ? toDecimal(r.get("doctor_payable_amount"))
                                : gross.subtract(comm).max(BigDecimal.ZERO);
                        totalGross = totalGross.add(gross);
                        totalComm = totalComm.add(comm);
                        totalNet = totalNet.add(net);
                    }
                }

                if (claimedIds.isEmpty()) continue;

                Map<String, Object> sample = group.get(0);
                String docName = joinName(sample.get("doc_fname"), sample.get("doc_lname"), "Doctor");
                String netStr = "₹" + totalNet.setScale(2, RoundingMode.HALF_UP).toPlainString();
                String grossStr = "₹" + totalGross.setScale(2, RoundingMode.HALF_UP).toPlainString();
                String commStr = "₹" + totalComm.setScale(2, RoundingMode.HALF_UP).toPlainString();
                String utr = cleanReferenceId(asString(sample.get("settlement_utr")), claimedIds.get(0));
                String rawDest = asString(sample.get("settlement_destination"));
                String rawMode = asString(sample.get("settlement_mode"));
                String destinationText = !rawDest.isBlank()
                        ? rawDest
                        : ("UPI_TRANSFER".equalsIgnoreCase(rawMode) ? "UPI account" : "registered bank account");
                int sessionsCount = claimedIds.size();

                String patientContextForPush;
                String smsContextVar;
                if (sessionsCount == 1) {
                    patientContextForPush = "for your consultation with " + firstPatientName;
                    smsContextVar = firstPatientName;
                } else {
                    String namesJoined = String.join(", ", patientNamesSet);
                    patientContextForPush = namesJoined.isBlank()
                            ? ("for " + sessionsCount + " consultations")
                            : ("for " + sessionsCount + " consultations (" + namesJoined + ")");
                    smsContextVar = sessionsCount + " consultations";
                }

                // 1. Dynamic App Push Notification to Doctor
                String docFcm = asString(sample.get("doc_fcm"));
                if (!docFcm.isBlank()) {
                    String title = "Payout Settled • " + netStr;
                    String body = "Dear Dr. " + docName + ", " + netStr + " " + patientContextForPush
                            + " has been settled to your " + destinationText + ". Ref: " + utr;
                    fcmService.sendPushNotification(docFcm, title, body);
                }

                // 2. Dynamic MSG91 SMS to Doctor's Mobile Number (if DLT template configured)
                String docMobile = asString(sample.get("doc_mobile"));
                if (!docMobile.isBlank()) {
                    sendMsg91FlowSms(
                            msg91SettlementTemplateId,
                            docMobile,
                            Map.of(
                                    "var1", "Dr. " + docName,
                                    "var2", totalNet.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                                    "var3", smsContextVar,
                                    "var4", utr
                            )
                    );
                }

                // 3. Dynamic Styled HTML Email to Doctor
                String docEmail = asString(sample.get("doc_email"));
                if (!docEmail.isBlank() && docEmail.contains("@")) {
                    String patientsLabel = sessionsCount == 1
                            ? firstPatientName
                            : (patientNamesSet.isEmpty() ? (sessionsCount + " consultations") : (sessionsCount + " consultations (" + String.join(", ", patientNamesSet) + ")"));
                    sendDoctorSettlementHtmlEmail(docEmail, docName, sessionsCount, patientsLabel, destinationText, grossStr, commStr, netStr, utr);
                }

                log.info("Dispatched dynamic settlement notification to Dr. '{}' (mobile={}) for {} session(s) ({})",
                        docName, docMobile, sessionsCount, netStr);
            }
        } catch (Exception e) {
            log.warn("Error dispatching doctor settlement notifications: {}", e.getMessage());
        }
    }

    private void sendMsg91FlowSms(String templateId, String rawMobile, Map<String, String> vars) {
        try {
            if (msg91AuthKey == null || msg91AuthKey.isBlank() || templateId == null || templateId.isBlank()) {
                return;
            }
            String digits = rawMobile.replaceAll("[^0-9]", "");
            if (digits.length() == 10) digits = "91" + digits;
            else if (digits.length() == 11 && digits.startsWith("0")) digits = "91" + digits.substring(1);

            JSONObject recipient = new JSONObject();
            recipient.put("mobiles", digits);
            for (Map.Entry<String, String> entry : vars.entrySet()) {
                recipient.put(entry.getKey(), entry.getValue());
            }

            JSONObject payload = new JSONObject();
            payload.put("template_id", templateId.trim());
            payload.put("short_url", "0");
            payload.put("recipients", new JSONArray().put(recipient));

            HttpHeaders headers = new HttpHeaders();
            headers.set("authkey", msg91AuthKey.trim());
            headers.set("Content-Type", "application/json");

            RestTemplate restTemplate = new RestTemplate();
            restTemplate.exchange(
                    "https://control.msg91.com/api/v5/flow/",
                    HttpMethod.POST,
                    new HttpEntity<>(payload.toString(), headers),
                    String.class
            );
        } catch (Exception e) {
            log.warn("MSG91 flow SMS failed for {}: {}", rawMobile, e.getMessage());
        }
    }

    private void sendRefundHtmlEmail(
            String toEmail,
            String userName,
            String doctorName,
            String schedule,
            String amountStr,
            String refundRef,
            String reason) {
        try {
            if (senderEmail == null || senderEmail.isBlank()) return;
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "GoodMood Support");
            helper.setTo(toEmail);
            helper.setSubject("Refund Initiated (" + amountStr + ") - GoodMood Consultation");

            String html = """
                    <div style="font-family:Inter,Arial,sans-serif;max-width:560px;margin:0 auto;border:1px solid #e5e7eb;border-radius:14px;overflow:hidden;background:#ffffff;">
                      <div style="background:#0B8843;padding:20px 24px;color:#ffffff;">
                        <h2 style="margin:0;font-size:18px;">GoodMood Refund Confirmation</h2>
                      </div>
                      <div style="padding:24px;color:#1f2937;font-size:14px;line-height:1.6;">
                        <p style="margin-top:0;">Dear <strong>%s</strong>,</p>
                        <p>Your refund of <strong style="color:#0B8843;">%s</strong> for your consultation with <strong>%s</strong> %s has been initiated to your original payment method.</p>
                        <div style="background:#f8fafc;border:1px solid #e2e8f0;border-radius:10px;padding:14px 16px;margin:16px 0;">
                          <div><strong>Refund Amount:</strong> %s</div>
                          <div><strong>Refund Reference ID:</strong> %s</div>
                          <div><strong>Reason:</strong> %s</div>
                        </div>
                        <p style="font-size:12px;color:#64748b;margin-bottom:0;">Note: Refunds to UPI usually reflect shortly or within 24 hours, while Card/NetBanking refunds take 3–5 business days depending on your bank.</p>
                      </div>
                    </div>
                    """.formatted(userName, amountStr, doctorName, schedule, amountStr, refundRef, reason);

            helper.setText(html, true);
            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Failed to send refund email to {}: {}", toEmail, e.getMessage());
        }
    }

    private void sendDoctorSettlementHtmlEmail(
            String toEmail,
            String docName,
            int sessionsCount,
            String patientsLabel,
            String destinationText,
            String grossStr,
            String commStr,
            String netStr,
            String utr) {
        try {
            if (senderEmail == null || senderEmail.isBlank()) return;
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "GoodMood Payouts");
            helper.setTo(toEmail);
            helper.setSubject("Payout Settled (" + netStr + ") - GoodMood");

            String detailRowLabel = sessionsCount == 1 ? "Patient Name" : "Consultations Settled";
            String introDetail = sessionsCount == 1 ? ("for your consultation with <strong>" + patientsLabel + "</strong> ") : "";

            String html = """
                    <div style="font-family:Inter,Arial,sans-serif;max-width:560px;margin:0 auto;border:1px solid #e5e7eb;border-radius:14px;overflow:hidden;background:#ffffff;">
                      <div style="background:#0B8843;padding:20px 24px;color:#ffffff;">
                        <h2 style="margin:0;font-size:18px;">GoodMood Consultation Payout Settled</h2>
                      </div>
                      <div style="padding:24px;color:#1f2937;font-size:14px;line-height:1.6;">
                        <p style="margin-top:0;">Dear <strong>Dr. %s</strong>,</p>
                        <p>Your payout of <strong style="color:#0B8843;">%s</strong> %shas been settled to your <strong>%s</strong>.</p>
                        <div style="background:#f8fafc;border:1px solid #e2e8f0;border-radius:10px;padding:14px 16px;margin:16px 0;">
                          <div><strong>%s:</strong> %s</div>
                          <div><strong>Settled To:</strong> %s</div>
                          <div><strong>Gross Consultation Fee:</strong> %s</div>
                          <div><strong>Platform Commission:</strong> -%s</div>
                          <div style="margin-top:6px;padding-top:6px;border-top:1px solid #cbd5e1;"><strong>Net Amount Credited:</strong> <span style="color:#0B8843;font-weight:700;">%s</span></div>
                          <div><strong>UTR / Reference ID:</strong> %s</div>
                        </div>
                        <p style="font-size:12px;color:#64748b;margin-bottom:0;">Thank you for supporting patients on GoodMood!</p>
                      </div>
                    </div>
                    """.formatted(docName, netStr, introDetail, destinationText, detailRowLabel, patientsLabel, destinationText, grossStr, commStr, netStr, utr);

            helper.setText(html, true);
            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Failed to send settlement email to {}: {}", toEmail, e.getMessage());
        }
    }

    private String cleanReferenceId(String rawUtr, Long fallbackTxId) {
        if (rawUtr == null || rawUtr.isBlank()) {
            return "GMPAY" + String.format("%06d", fallbackTxId != null ? fallbackTxId : 1L);
        }
        String trimmed = rawUtr.trim();
        if (trimmed.startsWith("MANUAL_")) {
            String suffix = trimmed.substring("MANUAL_".length());
            if (suffix.length() > 8) suffix = suffix.substring(suffix.length() - 8);
            return "GMPAY" + suffix;
        }
        if (trimmed.startsWith("MAN_UTR_")) {
            String suffix = trimmed.substring("MAN_UTR_".length()).replace("_", "");
            if (suffix.length() > 10) suffix = suffix.substring(suffix.length() - 10);
            return "GMPAY" + suffix;
        }
        return trimmed;
    }

    private String joinName(Object first, Object last, String fallback) {
        String f = first != null ? String.valueOf(first).trim() : "";
        String l = last != null ? String.valueOf(last).trim() : "";
        String full = (f + " " + l).trim();
        return full.isEmpty() ? fallback : full;
    }

    private String asString(Object obj) {
        return obj != null ? String.valueOf(obj).trim() : "";
    }

    private BigDecimal toDecimal(Object obj) {
        if (obj == null) return BigDecimal.ZERO;
        if (obj instanceof BigDecimal bd) return bd;
        if (obj instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try {
            return new BigDecimal(String.valueOf(obj));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }
}
