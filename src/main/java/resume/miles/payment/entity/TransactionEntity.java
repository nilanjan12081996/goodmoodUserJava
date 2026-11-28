package resume.miles.payment.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import resume.miles.doctorlist.entity.DoctorAppointmentEntity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "transaction_history")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransactionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", referencedColumnName = "id", insertable = false, updatable = false)
    private DoctorAppointmentEntity appointment;

    @Column(name = "transaction_id", nullable = false)
    private String transactionId;

    @Column(name = "transaction_code", nullable = false)
    private String transactionCode;

    @Column(name = "transaction_price", nullable = false)
    private BigDecimal transactionPrice;

    @Column(name = "status", nullable = false)
    private Integer status;

    @Column(name = "transaction_status", nullable = false)
    private String transactionStatus;

    @Column(name = "is_paid")
    private Integer isPaid;

    @Column(name = "commission_percentage")
    private BigDecimal commissionPercentage;

    @Column(name = "commission_amount")
    private BigDecimal commissionAmount;

    @Column(name = "doctor_payable_amount")
    private BigDecimal doctorPayableAmount;

    @Column(name = "main_category_id")
    private Long mainCategoryId;

    @Column(name = "main_category_name")
    private String mainCategoryName;

    @Column(name = "settlement_mode")
    private String settlementMode;

    @Column(name = "settlement_utr")
    private String settlementUtr;

    @Column(name = "settled_at")
    private LocalDateTime settledAt;

    @Column(name = "refund_id")
    private String refundId;

    @Column(name = "refund_amount")
    private BigDecimal refundAmount;

    @Column(name = "refund_reason")
    private String refundReason;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    public Integer getIsPaid() {
        return isPaid;
    }

    public void setIsPaid(Integer isPaid) {
        this.isPaid = isPaid;
    }

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
