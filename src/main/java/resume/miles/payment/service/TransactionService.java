package resume.miles.payment.service;

import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.CrossOrigin;
import resume.miles.config.firebase.FcmService;
import resume.miles.doctorlist.entity.AppointmentPatientEntity;
import resume.miles.doctorlist.entity.DoctorAppointmentEntity;
import resume.miles.doctorlist.repository.AppointmentPatientRepository;
import resume.miles.doctorlist.repository.DoctorAppointmentRepository;
import resume.miles.doctorlist.repository.DoctorRepository;
import resume.miles.userregister.repository.UserRepository;
import resume.miles.payment.dto.CreadDto;
import org.springframework.data.jpa.domain.Specification;
import resume.miles.payment.dto.*;
import resume.miles.payment.entity.TransactionEntity;

import resume.miles.payment.mapper.TransactionMapper;
import resume.miles.payment.repository.TransactionRepository;
import resume.miles.payment.specification.TransactionSpecification;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class TransactionService {

    private final TransactionRepository transactionRepository;

    private final AppointmentPatientRepository appointmentPatientRepository;
    private final DoctorAppointmentRepository doctorAppointmentRepository;
    private final DoctorRepository doctorRepository;
    private final UserRepository userRepository;
    private final FcmService fcmService;
    private final resume.miles.doctorlist.service.AppointmentEmailService appointmentEmailService;
    private final JdbcTemplate jdbcTemplate;

    @Value("${razorpay.key.id}")
    private String razorpayKeyId;

    @Value("${razorpay.key.secret}")
    private String razorpayKeySecret;

    public TransactionDto createRazorpayIntent(TransactionDetailsDto detailsDto) throws RazorpayException {

        Long apptId = detailsDto.getAppointmentId();
        DoctorAppointmentEntity appt = (apptId != null)
                ? doctorAppointmentRepository.findById(apptId).orElse(null)
                : null;
        boolean exists = (apptId != null) && (
                appt != null
                || appointmentPatientRepository.findByAppointmentId(apptId).isPresent()
                || appointmentPatientRepository.existsById(apptId)
        );
        if (!exists) {
            throw new RuntimeException("Appointment Not Found");
        }

        BigDecimal orderPrice = detailsDto.getPrice();
        if (orderPrice == null || orderPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new RuntimeException("Invalid consultation fee. Booking with ₹0 is not allowed.");
        }

        // Authoritative backend guard: ensure doctor has an active service (> ₹0) configured
        if (appt != null && appt.getDoctorId() != null) {
            String priceColumn = (appt.getCalltype() != null && appt.getCalltype() == 1L)
                    ? "video_call_price"
                    : "voice_call_price";
            List<BigDecimal> configuredPrices = Collections.emptyList();

            if (appt.getSupportId() != null) {
                configuredPrices = jdbcTemplate.queryForList(
                        "SELECT " + priceColumn + " FROM doctor_services WHERE doctor_id = ? AND status = 1 AND suport_category_id = ? AND " + priceColumn + " > 0 ORDER BY id ASC LIMIT 1",
                        BigDecimal.class,
                        appt.getDoctorId(),
                        appt.getSupportId()
                );
                if (configuredPrices.isEmpty()) {
                    configuredPrices = jdbcTemplate.queryForList(
                            "SELECT ds." + priceColumn + " FROM doctor_services ds JOIN supportcategories sc ON sc.id = ? WHERE ds.doctor_id = ? AND ds.status = 1 AND ds.suport_category_id = sc.parent_id AND ds." + priceColumn + " > 0 ORDER BY ds.id ASC LIMIT 1",
                            BigDecimal.class,
                            appt.getSupportId(),
                            appt.getDoctorId()
                    );
                }
            } else {
                configuredPrices = jdbcTemplate.queryForList(
                        "SELECT " + priceColumn + " FROM doctor_services WHERE doctor_id = ? AND status = 1 AND " + priceColumn + " > 0 ORDER BY id ASC LIMIT 1",
                        BigDecimal.class,
                        appt.getDoctorId()
                );
            }

            if (configuredPrices.isEmpty() || configuredPrices.get(0) == null || configuredPrices.get(0).compareTo(BigDecimal.ZERO) <= 0) {
                throw new RuntimeException("This expert has not configured consultation pricing yet.");
            }
            orderPrice = configuredPrices.get(0);
        }

        Optional<TransactionEntity> existingPendingTxn = transactionRepository
                .findFirstByAppointmentIdAndTransactionStatus(detailsDto.getAppointmentId(), "PENDING");
        if (existingPendingTxn.isPresent()) {
            TransactionEntity existing = existingPendingTxn.get();
            if (existing.getTransactionPrice() != null
                    && existing.getTransactionPrice().compareTo(BigDecimal.ZERO) > 0
                    && existing.getTransactionPrice().compareTo(orderPrice) == 0) {
                return fristSave(existing);
            }
        }

        RazorpayClient razorpay = new RazorpayClient(razorpayKeyId, razorpayKeySecret);

        JSONObject orderRequest = new JSONObject();
        BigDecimal amountInPaise = orderPrice.multiply(new BigDecimal("100"));
        orderRequest.put("amount", amountInPaise.intValue());
        orderRequest.put("currency", "INR");
        orderRequest.put("receipt", "txn_" + System.currentTimeMillis());

        Order order = razorpay.orders.create(orderRequest);
        String razorpayOrderId = order.get("id");

        TransactionEntity entity = new TransactionEntity();
        entity.setAppointmentId(detailsDto.getAppointmentId());
        entity.setTransactionPrice(orderPrice);

        entity.setTransactionId(razorpayOrderId);
        entity.setTransactionCode("REQ_" + System.currentTimeMillis());
        entity.setStatus(1);
        entity.setTransactionStatus("PENDING");
        entity.setIsPaid(0);

        return fristSave(entity);
    }
    public TransactionDto fristSave(TransactionEntity transactionEntity) {

        TransactionEntity savedEntity = transactionRepository.save(transactionEntity);

        TransactionDto dto = TransactionDto.builder()
                .id(savedEntity.getId())
                .appointmentId(savedEntity.getAppointmentId())
                .transactionId(savedEntity.getTransactionId())
                .transactionCode(savedEntity.getTransactionCode())
                .transactionPrice(savedEntity.getTransactionPrice())
                .status(savedEntity.getStatus())
                .transactionStatus(savedEntity.getTransactionStatus())
                .razorpayKeyId(razorpayKeyId)
                .build();

        return dto;
    }
    @Transactional
    public TransactionDto verifyPayment(PaymentVerificationDto verificationDto) throws Exception {


        JSONObject options = new JSONObject();
        options.put("razorpay_order_id", verificationDto.getRazorpayOrderId());
        options.put("razorpay_payment_id", verificationDto.getRazorpayPaymentId());
        options.put("razorpay_signature", verificationDto.getRazorpaySignature());


        boolean isValidSignature = Utils.verifyPaymentSignature(options, razorpayKeySecret);

        if (!isValidSignature) {
            throw new RuntimeException("Payment signature verification failed. Potential tampering detected.");
        }


        TransactionEntity transaction = transactionRepository.findByTransactionIdAndAppointmentId(verificationDto.getRazorpayOrderId(),verificationDto.getAppointmentId())
                .orElseThrow(() -> new RuntimeException("Transaction not found for Order ID: " + verificationDto.getRazorpayOrderId()));

        if ("SUCCESS".equals(transaction.getTransactionStatus())) {
            return TransactionMapper.toDto(transaction);
        }
        transaction.setTransactionStatus("SUCCESS");
        // isPaid = 0 means unsettled to doctor (customer payment status is tracked via transactionStatus = SUCCESS)
        if (transaction.getIsPaid() == null) {
            transaction.setIsPaid(0);
        }
        transaction.setTransactionCode(verificationDto.getRazorpayPaymentId());

        // Confirm the appointment only after payment verification succeeds
        DoctorAppointmentEntity appointment = doctorAppointmentRepository
                .findById(verificationDto.getAppointmentId())
                .orElse(null);
        if (appointment != null) {
            appointment.setStatus(1L);
            doctorAppointmentRepository.save(appointment);

            // Lock in commission strictly from the Main Category (Mental Health Expert / Therapies)
            applyMainCategoryCommission(transaction, appointment);

            try {
                doctorRepository.findById(appointment.getDoctorId()).ifPresent(doctor -> {
                    if (doctor.getFcmToken() != null && !doctor.getFcmToken().trim().isEmpty()) {
                        fcmService.sendPushNotification(
                                doctor.getFcmToken(),
                                "New Appointment Booked",
                                "You have a new appointment scheduled on " + appointment.getDate() + " at " + appointment.getTimeonly()
                        );
                    }
                });

                userRepository.findById(appointment.getUserId()).ifPresent(user -> {
                    if (user.getFcmToken() != null && !user.getFcmToken().trim().isEmpty()) {
                        fcmService.sendPushNotification(
                                user.getFcmToken(),
                                "Appointment Confirmed",
                                "Your appointment is confirmed for " + appointment.getDate() + " at " + appointment.getTimeonly()
                        );
                    }
                });
            } catch (Exception e) {
                System.err.println("Failed to send push notification on verifyPayment: " + e.getMessage());
            }
        }
        
        try {
            appointmentEmailService.sendAppointmentConfirmationEmailsAsync(verificationDto.getAppointmentId());
        } catch (Exception e) {
            System.err.println("Failed to trigger email confirmation on verifyPayment: " + e.getMessage());
        }

        return fristSave(transaction);
    }


    public List<UserTransactionHistoryDto> getTransactionHistory(Long userId, String doctorName) {
        Specification<TransactionEntity> spec = Specification.where(TransactionSpecification.hasUserId(userId));
        if (doctorName != null && !doctorName.isEmpty()) {
            spec = spec.and(TransactionSpecification.searchByDoctorName(doctorName));
        }

        List<TransactionEntity> transactions = transactionRepository.findAll(spec);

        return transactions.stream().map(txn -> {
            String drName = "Unknown Doctor";
            if (txn.getAppointment() != null && txn.getAppointment().getDoctor() != null) {
                drName = "Dr. " + txn.getAppointment().getDoctor().getFirstName() + " " + txn.getAppointment().getDoctor().getLastName();
            }

            String statusDesc = txn.getTransactionStatus();
            if ("SUCCESS".equalsIgnoreCase(statusDesc)) {
                statusDesc = "Paid via Razorpay";
            } else if ("REFUNDED".equalsIgnoreCase(statusDesc)) {
                statusDesc = "Refunded to original account";
            } else if ("PENDING".equalsIgnoreCase(statusDesc)) {
                statusDesc = "Processing payment";
            } else if ("FAILED".equalsIgnoreCase(statusDesc)) {
                statusDesc = "Payment failed";
            }

            return UserTransactionHistoryDto.builder()
                    .id(txn.getId())
                    .doctorName("Session with " + drName)
                    .amount(txn.getTransactionPrice())
                    .transactionStatus(statusDesc)
                    .status(txn.getStatus())
                    .date(txn.getCreatedAt())
                    .build();
        }).collect(Collectors.toList());
    }

    public CreadDto cead(){
        CreadDto cread = CreadDto.builder()
                .publish(razorpayKeyId)
                .secret(razorpayKeySecret)
                .build();

        return cread;
    }

    private void applyMainCategoryCommission(TransactionEntity transaction, DoctorAppointmentEntity appointment) {
        try {
            Long candidateCategoryId = appointment.getSupportId();
            if (candidateCategoryId == null && appointment.getDoctorId() != null) {
                List<Long> serviceCategoryIds = jdbcTemplate.queryForList(
                        "SELECT suport_category_id FROM doctor_services WHERE doctor_id = ? AND status = 1 AND suport_category_id IS NOT NULL ORDER BY id ASC LIMIT 1",
                        Long.class,
                        appointment.getDoctorId()
                );
                if (!serviceCategoryIds.isEmpty()) {
                    candidateCategoryId = serviceCategoryIds.get(0);
                } else {
                    List<Long> mapCategoryIds = jdbcTemplate.queryForList(
                            "SELECT support_id FROM doctorsupportmaps WHERE doctor_id = ? AND status = 1 AND support_id IS NOT NULL ORDER BY id ASC LIMIT 1",
                            Long.class,
                            appointment.getDoctorId()
                    );
                    if (!mapCategoryIds.isEmpty()) {
                        candidateCategoryId = mapCategoryIds.get(0);
                    }
                }
            }

            Long rootCategoryId = null;
            String rootCategoryName = null;

            if (candidateCategoryId != null) {
                List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                        "SELECT id, name, parent_id FROM supportcategories WHERE id = ? LIMIT 1",
                        candidateCategoryId
                );
                if (!rows.isEmpty()) {
                    Map<String, Object> row = rows.get(0);
                    Object parentObj = row.get("parent_id");
                    if (parentObj != null && ((Number) parentObj).longValue() > 0) {
                        Long parentId = ((Number) parentObj).longValue();
                        List<Map<String, Object>> parentRows = jdbcTemplate.queryForList(
                                "SELECT id, name FROM supportcategories WHERE id = ? LIMIT 1",
                                parentId
                        );
                        if (!parentRows.isEmpty()) {
                            rootCategoryId = ((Number) parentRows.get(0).get("id")).longValue();
                            rootCategoryName = String.valueOf(parentRows.get(0).get("name"));
                        } else {
                            rootCategoryId = parentId;
                        }
                    } else {
                        rootCategoryId = ((Number) row.get("id")).longValue();
                        rootCategoryName = String.valueOf(row.get("name"));
                    }
                }
            }

            BigDecimal pct = BigDecimal.ZERO;
            if (rootCategoryId != null) {
                List<BigDecimal> charges = jdbcTemplate.queryForList(
                        "SELECT CAST(charge AS DECIMAL(5,2)) FROM `support-platform-charges` WHERE suport_category = ? AND status = 1 ORDER BY id DESC LIMIT 1",
                        BigDecimal.class,
                        rootCategoryId
                );
                if (!charges.isEmpty() && charges.get(0) != null) {
                    pct = charges.get(0);
                }
            }

            BigDecimal gross = transaction.getTransactionPrice() != null ? transaction.getTransactionPrice() : BigDecimal.ZERO;
            BigDecimal commissionAmt = gross.multiply(pct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            BigDecimal netPayable = gross.subtract(commissionAmt).max(BigDecimal.ZERO);

            transaction.setMainCategoryId(rootCategoryId);
            transaction.setMainCategoryName(rootCategoryName);
            transaction.setCommissionPercentage(pct);
            transaction.setCommissionAmount(commissionAmt);
            transaction.setDoctorPayableAmount(netPayable);
        } catch (Exception e) {
            System.err.println("Could not compute main category commission on verifyPayment: " + e.getMessage());
        }
    }
}
