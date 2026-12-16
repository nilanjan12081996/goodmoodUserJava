package resume.miles.payment.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentSchemaInitializer {

    private final JdbcTemplate jdbcTemplate;

    @Value("${razorpay.key.id:}")
    private String razorpayKeyId;

    @Value("${razorpay.key.secret:}")
    private String razorpayKeySecret;

    private static final String SHARED_AES_SECRET = "@#?.MAstrDataMakeBYmeForThisGoodMoodProjEct";

    @PostConstruct
    public void initSchemaAndSyncGatewayKeys() {
        ensureColumn("transaction_history", "commission_percentage", "DECIMAL(5,2) NULL");
        ensureColumn("transaction_history", "commission_amount", "DECIMAL(10,2) NULL");
        ensureColumn("transaction_history", "doctor_payable_amount", "DECIMAL(10,2) NULL");
        ensureColumn("transaction_history", "main_category_id", "BIGINT NULL");
        ensureColumn("transaction_history", "main_category_name", "VARCHAR(255) NULL");
        ensureColumn("transaction_history", "settlement_mode", "VARCHAR(50) NULL");
        ensureColumn("transaction_history", "settlement_destination", "VARCHAR(255) NULL");
        ensureColumn("transaction_history", "settlement_utr", "VARCHAR(255) NULL");
        ensureColumn("transaction_history", "settled_at", "DATETIME NULL");
        ensureColumn("transaction_history", "refund_id", "VARCHAR(255) NULL");
        ensureColumn("transaction_history", "refund_amount", "DECIMAL(10,2) NULL");
        ensureColumn("transaction_history", "refund_reason", "VARCHAR(500) NULL");
        ensureColumn("transaction_history", "refunded_at", "DATETIME NULL");
        ensureNotificationColumnWithExistingBackfill("user_refund_notified", "transaction_status = 'REFUNDED'");
        ensureNotificationColumnWithExistingBackfill("doctor_settle_notified", "is_paid = 1");

        ensureColumn("doctor_appointments", "doctor_joined", "TINYINT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "doctor_joined_at", "DATETIME NULL");
        ensureColumn("doctor_appointments", "patient_joined", "TINYINT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "patient_joined_at", "DATETIME NULL");
        ensureColumn("doctor_appointments", "doctor_call_attempts", "INT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "doctor_last_call_at", "DATETIME NULL");
        ensureColumn("doctor_appointments", "doctor_late_minutes", "INT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "patient_online", "TINYINT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "patient_first_online_at", "DATETIME NULL");
        ensureColumn("doctor_appointments", "patient_last_online_at", "DATETIME NULL");
        ensureColumn("doctor_appointments", "patient_ready_pings", "INT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "total_talk_seconds", "INT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "connected_segments", "INT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "patient_declined_count", "INT NOT NULL DEFAULT 0");
        ensureColumn("doctor_appointments", "last_end_reason", "VARCHAR(60) NULL");
        ensureColumn("doctor_appointments", "last_ended_by", "VARCHAR(30) NULL");

        ensureCallEventsTable();

        ensureColumn("users", "is_tester", "TINYINT(1) NOT NULL DEFAULT 0");
        ensureColumn("doctors", "is_tester", "TINYINT(1) NOT NULL DEFAULT 0");
        ensureGooglePlayTestUser();

        syncRazorpayKeysToSystemSettingsIfMissing();
    }

    private void ensureGooglePlayTestUser() {
        final String testMobile = "9999900001";
        final String testEmail = "playtest.user@goodmood.solutions";
        final String testUsername = "playtest_user";
        final String testAvatar = "https://newadminapigoodmood.goodmood.solutions/uploads/image/supportcategory/1795875273790.jpg";
        try {
            Integer existingByEmail = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE email = ? AND mobile <> ?",
                    Integer.class,
                    testEmail, testMobile
            );
            String emailToUse = (existingByEmail != null && existingByEmail > 0) ? null : testEmail;

            Integer existingByMobile = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE mobile = ?",
                    Integer.class,
                    testMobile
            );
            if (existingByMobile != null && existingByMobile > 0) {
                jdbcTemplate.update(
                        "UPDATE users SET is_tester = 1, status = 1, is_deleted = 0, email_verified = 1, " +
                                "f_name = CASE WHEN f_name IS NULL OR TRIM(f_name) = '' THEN 'Google' ELSE f_name END, " +
                                "l_name = CASE WHEN l_name IS NULL OR TRIM(l_name) = '' THEN 'Reviewer' ELSE l_name END, " +
                                "email = CASE WHEN (email IS NULL OR TRIM(email) = '') AND ? IS NOT NULL THEN ? ELSE email END, " +
                                "gender = COALESCE(gender, 1), " +
                                "date_of_birth = COALESCE(date_of_birth, '1995-01-15'), " +
                                "avatar = CASE WHEN avatar IS NULL OR TRIM(avatar) = '' THEN ? ELSE avatar END, " +
                                "updated_at = NOW() " +
                                "WHERE mobile = ?",
                        emailToUse, emailToUse, testAvatar, testMobile
                );
                return;
            }
            Integer existingByUsername = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE username = ?",
                    Integer.class,
                    testUsername
            );
            String usernameToUse = (existingByUsername != null && existingByUsername > 0)
                    ? ("goodmood_" + testMobile)
                    : testUsername;
            jdbcTemplate.update(
                    "INSERT INTO users (f_name, l_name, username, email, mobile, avatar, gender, date_of_birth, email_verified, status, is_deleted, is_tester, created_at, updated_at) " +
                            "VALUES (?, ?, ?, ?, ?, ?, 1, '1995-01-15', 1, 1, 0, 1, NOW(), NOW())",
                    "Google", "Reviewer", usernameToUse, emailToUse, testMobile, testAvatar
            );
            log.info("Seeded default Google Play test user account: {}", testMobile);
        } catch (Exception e) {
            log.warn("Could not ensure Google Play test user account: {}", e.getMessage());
        }
    }

    private void ensureCallEventsTable() {
        try {
            jdbcTemplate.execute("""
                    CREATE TABLE IF NOT EXISTS `appointment_call_events` (
                      `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                      `appointment_id` BIGINT NOT NULL,
                      `actor` VARCHAR(20) NOT NULL,
                      `event_type` VARCHAR(50) NOT NULL,
                      `duration_seconds` INT NULL,
                      `note` VARCHAR(500) NULL,
                      `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      INDEX `idx_appt_call_events_appt` (`appointment_id`)
                    )
                    """);
        } catch (Exception e) {
            log.warn("Could not ensure appointment_call_events table: {}", e.getMessage());
        }
    }

    private void ensureColumn(String tableName, String columnName, String columnDefinition) {
        try {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                    Integer.class,
                    tableName,
                    columnName
            );
            if (count == null || count == 0) {
                jdbcTemplate.execute("ALTER TABLE `" + tableName + "` ADD COLUMN `" + columnName + "` " + columnDefinition);
                log.info("Added column {}.{}", tableName, columnName);
            }
        } catch (Exception e) {
            log.warn("Could not ensure column {}.{}: {}", tableName, columnName, e.getMessage());
        }
    }

    private void ensureNotificationColumnWithExistingBackfill(String columnName, String historicalConditionSql) {
        try {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'transaction_history' AND COLUMN_NAME = ?",
                    Integer.class,
                    columnName
            );
            if (count == null || count == 0) {
                jdbcTemplate.execute("ALTER TABLE `transaction_history` ADD COLUMN `" + columnName + "` TINYINT NOT NULL DEFAULT 0");
                // Mark historical pre-existing records as already notified so only new refunds/settlements trigger alerts
                jdbcTemplate.update("UPDATE `transaction_history` SET `" + columnName + "` = 1 WHERE " + historicalConditionSql);
                log.info("Added and initialized notification flag transaction_history.{}", columnName);
            }
        } catch (Exception e) {
            log.warn("Could not ensure notification column {}: {}", columnName, e.getMessage());
        }
    }

    private void syncRazorpayKeysToSystemSettingsIfMissing() {
        try {
            if (razorpayKeyId == null || razorpayKeyId.isBlank() || razorpayKeySecret == null || razorpayKeySecret.isBlank()) {
                return;
            }
            Integer tableExists = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'system_settings'",
                    Integer.class
            );
            if (tableExists == null || tableExists == 0) {
                return;
            }
            upsertSettingIfAbsent("razorpay_key_id", encrypt(razorpayKeyId.trim()), "Razorpay Key ID for Refunds");
            upsertSettingIfAbsent("razorpay_key_secret", encrypt(razorpayKeySecret.trim()), "Razorpay Key Secret for Refunds");
        } catch (Exception e) {
            log.warn("Could not sync Razorpay keys to system_settings: {}", e.getMessage());
        }
    }

    private void upsertSettingIfAbsent(String key, String encryptedValue, String description) {
        List<String> existing = jdbcTemplate.queryForList(
                "SELECT setting_value FROM system_settings WHERE setting_key = ?",
                String.class,
                key
        );
        if (existing.isEmpty()) {
            jdbcTemplate.update(
                    "INSERT INTO system_settings (setting_key, setting_value, description, created_at, updated_at) VALUES (?, ?, ?, NOW(), NOW())",
                    key, encryptedValue, description
            );
        } else if (existing.get(0) == null || existing.get(0).isBlank()) {
            jdbcTemplate.update(
                    "UPDATE system_settings SET setting_value = ?, updated_at = NOW() WHERE setting_key = ?",
                    encryptedValue, key
            );
        }
    }

    private String encrypt(String value) throws Exception {
        byte[] keyBytes = MessageDigest.getInstance("SHA-256").digest(SHARED_AES_SECRET.getBytes(StandardCharsets.UTF_8));
        SecretKeySpec secretKey = new SecretKeySpec(keyBytes, "AES");
        Cipher cipher = Cipher.getInstance("AES");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey);
        return Base64.getEncoder().encodeToString(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }
}
