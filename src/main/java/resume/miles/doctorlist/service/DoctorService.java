package resume.miles.doctorlist.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import resume.miles.doctorlist.dto.AddDoctorReviewDTO;
import resume.miles.doctorlist.dto.DoctorAvailabilityDTO;
import resume.miles.doctorlist.dto.DoctorDetailsDTO;
import resume.miles.doctorlist.dto.DoctorListDTO;
import resume.miles.doctorlist.dto.DoctorReviewDTO;
import resume.miles.doctorlist.entity.DoctorEntity;
import resume.miles.doctorlist.entity.DoctorTimeslotEntity;
import resume.miles.doctorlist.entity.DoctorSlotTimingEntity;
import resume.miles.doctorlist.entity.DoctorReviewEntity;
import resume.miles.doctorlist.entity.DoctorServiceEntity;
import resume.miles.doctorlist.repository.DoctorRepository;
import resume.miles.doctorlist.repository.DoctorSlotTimingRepository;
import resume.miles.doctorlist.repository.DoctorTimeslotRepository;
import resume.miles.doctorlist.repository.DoctorReviewRepository;
import resume.miles.doctorlist.repository.ContractTypeRepository;
import resume.miles.doctorlist.entity.ContractTypeEntity;
import resume.miles.doctorlist.dto.DoctorPackageDTO;
import resume.miles.doctorlist.repository.DoctorAppointmentRepository;
import resume.miles.doctorlist.entity.DoctorAppointmentEntity;
import resume.miles.doctorlist.dto.BookAppointmentDTO;
import resume.miles.doctorlist.repository.specification.DoctorReviewSpecification;
import resume.miles.doctorlist.repository.specification.DoctorSpecification;
import org.springframework.data.jpa.domain.Specification;
import resume.miles.doctorlist.repository.AppointmentPatientRepository;
import resume.miles.doctorlist.entity.AppointmentPatientEntity;
import resume.miles.doctorlist.dto.UserAppointmentDTO;
import resume.miles.doctorlist.dto.AppointmentDetailsDTO;
import resume.miles.userregister.repository.UserRepository;
import resume.miles.userregister.entity.UserEntity;
import resume.miles.supportcategory.repository.SupportCategoryRepository;
import resume.miles.supportcategory.entity.SupportCategoryEntity;

import java.time.LocalTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

import resume.miles.payment.repository.TransactionRepository;
import resume.miles.config.firebase.FcmService;

@Service
public class DoctorService {

    private final DoctorRepository doctorRepository;
    private final DoctorTimeslotRepository doctorTimeslotRepository;
    private final DoctorSlotTimingRepository doctorSlotTimingRepository;
    private final DoctorReviewRepository doctorReviewRepository;
    private final ContractTypeRepository contractTypeRepository;
    private final DoctorAppointmentRepository doctorAppointmentRepository;
    private final AppointmentPatientRepository appointmentPatientRepository;
    private final UserRepository userRepository;
    private final SupportCategoryRepository supportCategoryRepository;
    private final FcmService fcmService;
    private final AppointmentEmailService appointmentEmailService;
    private final TransactionRepository transactionRepository;

    public DoctorService(DoctorRepository doctorRepository, 
                         DoctorTimeslotRepository doctorTimeslotRepository,
                         DoctorSlotTimingRepository doctorSlotTimingRepository,
                         DoctorReviewRepository doctorReviewRepository,
                         ContractTypeRepository contractTypeRepository,
                         DoctorAppointmentRepository doctorAppointmentRepository,
                         AppointmentPatientRepository appointmentPatientRepository,
                         UserRepository userRepository,
                         SupportCategoryRepository supportCategoryRepository,
                         FcmService fcmService,
                         AppointmentEmailService appointmentEmailService,
                         TransactionRepository transactionRepository) {
        this.doctorRepository = doctorRepository;
        this.doctorTimeslotRepository = doctorTimeslotRepository;
        this.doctorSlotTimingRepository = doctorSlotTimingRepository;
        this.doctorReviewRepository = doctorReviewRepository;
        this.contractTypeRepository = contractTypeRepository;
        this.doctorAppointmentRepository = doctorAppointmentRepository;
        this.appointmentPatientRepository = appointmentPatientRepository;
        this.userRepository = userRepository;
        this.supportCategoryRepository = supportCategoryRepository;
        this.fcmService = fcmService;
        this.appointmentEmailService = appointmentEmailService;
        this.transactionRepository = transactionRepository;
    }

//    @Transactional(readOnly = true)
//    public List<DoctorListDTO> getAllDoctors(Long supportId) {
//        Specification<DoctorEntity> spec = Specification.where(DoctorSpecification.isActiveDoctor());
//
//        if (supportId != null) {
//            spec = spec.and(DoctorSpecification.hasSupportId(supportId));
//        }
//
//        // Fetch all average ratings to avoid N+1 and handle different numeric types from DB
//        Map<Long, Double> ratingsMap = new HashMap<>();
//        doctorReviewRepository.findAllAverageRatingsGroupedByDoctor().forEach(res -> {
//            if (res != null && res.length >= 2 && res[0] != null) {
//                Long docId = ((Number) res[0]).longValue();
//                Double avgRating = (res[1] != null) ? ((Number) res[1]).doubleValue() : null;
//                ratingsMap.put(docId, avgRating);
//            }
//        });
//
//        return doctorRepository.findAll(spec).stream()
//            .map(doctor -> {
//                DoctorServiceEntity serviceMapping = null;
//                if (supportId != null) {
//                    serviceMapping = doctor.getDoctorServices().stream()
//                            .filter(s -> s.getSupportCategoryId().equals(supportId))
//                            .findFirst()
//                            .orElse(null);
//                }
//
//                // If supportId not provided or no mapping found for that supportId,
//                // fall back to first service mapping available
//                if (serviceMapping == null && !doctor.getDoctorServices().isEmpty()) {
//                    serviceMapping = doctor.getDoctorServices().iterator().next();
//                }
//
//                return DoctorListDTO.builder()
//                    .id(doctor.getId())
//                    .name(doctor.getFirstName() + " " + doctor.getLastName())
//                    .avatar(doctor.getAvatar())
//                    .experience(doctor.getDoctorAbout() != null ? doctor.getDoctorAbout().getExp() : null)
//                    .languages(doctor.getDoctorAbout() != null ? doctor.getDoctorAbout().getLanguage() : null)
//                    .specializations(doctor.getDoctorSpecializations().stream()
//                        .map(s -> s.getSpecialization().getName())
//                        .collect(Collectors.toList()))
//                    .rating(ratingsMap.get(doctor.getId()))
//                    .videoCallPrice(serviceMapping != null ? serviceMapping.getVideoCallPrice() : null)
//                    .voiceCallPrice(serviceMapping != null ? serviceMapping.getVoiceCallPrice() : null)
//                    .build();
//            })
//            .collect(Collectors.toList());
//    }
    private boolean hasValidServicePrice(DoctorServiceEntity s) {
        if (s == null) return false;
        if (s.getStatus() != null && s.getStatus() == 0) return false;
        double video = s.getVideoCallPrice() != null ? s.getVideoCallPrice() : 0.0;
        double voice = s.getVoiceCallPrice() != null ? s.getVoiceCallPrice() : 0.0;
        return video > 0.0 || voice > 0.0;
    }

    private DoctorServiceEntity resolveServiceMapping(DoctorEntity doctor, Long supportId) {
        if (doctor == null || doctor.getDoctorServices() == null || doctor.getDoctorServices().isEmpty()) {
            return null;
        }
        if (supportId != null) {
            DoctorServiceEntity exactMatch = doctor.getDoctorServices().stream()
                    .filter(this::hasValidServicePrice)
                    .filter(s -> s.getSupportCategoryId() != null && s.getSupportCategoryId().equals(supportId))
                    .findFirst()
                    .orElse(null);
            if (exactMatch != null) {
                return exactMatch;
            }

            Long parentId = supportCategoryRepository.findById(supportId)
                    .map(SupportCategoryEntity::getParentId)
                    .filter(pid -> pid != null && pid > 0)
                    .orElse(null);
            if (parentId != null) {
                DoctorServiceEntity parentMatch = doctor.getDoctorServices().stream()
                        .filter(this::hasValidServicePrice)
                        .filter(s -> s.getSupportCategoryId() != null && s.getSupportCategoryId().equals(parentId))
                        .findFirst()
                        .orElse(null);
                if (parentMatch != null) {
                    return parentMatch;
                }
            }
            // Do not fall back to another category's pricing when supportId is explicitly requested
            return null;
        }
        return doctor.getDoctorServices().stream()
                .filter(this::hasValidServicePrice)
                .findFirst()
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<DoctorListDTO> getAllDoctors(Long supportId) {
        return getAllDoctors(supportId, false);
    }

    @Transactional(readOnly = true)
    public List<DoctorListDTO> getAllDoctors(Long supportId, boolean includeTesters) {
        Specification<DoctorEntity> spec = Specification.where(DoctorSpecification.isActiveDoctor(includeTesters));

        if (supportId != null) {
            spec = spec.and(DoctorSpecification.hasSupportId(supportId));
        }

        // Fetch all average ratings to avoid N+1 and handle different numeric types from DB
        Map<Long, Double> ratingsMap = new HashMap<>();
        doctorReviewRepository.findAllAverageRatingsGroupedByDoctor().forEach(res -> {
            if (res != null && res.length >= 2 && res[0] != null) {
                Long docId = ((Number) res[0]).longValue();
                Double avgRating = (res[1] != null) ? ((Number) res[1]).doubleValue() : null;
                ratingsMap.put(docId, avgRating);
            }
        });

        return doctorRepository.findAll(spec).stream()
                .map(doctor -> {
                    DoctorServiceEntity serviceMapping = resolveServiceMapping(doctor, supportId);
                    if (!hasValidServicePrice(serviceMapping)) {
                        // Never expose a doctor without valid (> ₹0) pricing in customer listings
                        return null;
                    }

                    Double videoPrice = serviceMapping.getVideoCallPrice() != null && serviceMapping.getVideoCallPrice() > 0
                            ? serviceMapping.getVideoCallPrice()
                            : null;
                    Double voicePrice = serviceMapping.getVoiceCallPrice() != null && serviceMapping.getVoiceCallPrice() > 0
                            ? serviceMapping.getVoiceCallPrice()
                            : null;

                    return DoctorListDTO.builder()
                            .id(doctor.getId())
                            .name(doctor.getFirstName() + " " + doctor.getLastName())
                            .avatar(doctor.getAvatar())
                            .experience(doctor.getDoctorAbout() != null ? doctor.getDoctorAbout().getExp() : null)
                            .languages(doctor.getDoctorAbout() != null ? doctor.getDoctorAbout().getLanguage() : null)
                            .specializations(doctor.getDoctorSpecializations().stream()
                                    .filter(s -> s.getSpecialization() != null) // Added null safety check
                                    .map(s -> s.getSpecialization().getName())
                                    .collect(Collectors.toList()))
                            .rating(ratingsMap.get(doctor.getId()))
                            .videoCallPrice(videoPrice)
                            .voiceCallPrice(voicePrice)
                            .build();
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }
    @Transactional(readOnly = true)
    public DoctorDetailsDTO getDoctorDetails(Long id) {
        return getDoctorDetails(id, false);
    }

    @Transactional(readOnly = true)
    public DoctorDetailsDTO getDoctorDetails(Long id, boolean includeTesters) {
        DoctorEntity doctor = doctorRepository.findActiveDoctorByIdWithDetails(id);
        if (doctor == null || (!includeTesters && Boolean.TRUE.equals(doctor.getIsTester()))) {
            throw new RuntimeException("Doctor not found");
        }

        Double avgRating = doctorReviewRepository.findAverageRatingByDoctorId(id);
        Integer reviewsCount = doctorReviewRepository.countActiveReviewsByDoctorId(id);

        DoctorServiceEntity serviceMapping = resolveServiceMapping(doctor, null);
        Double videoPrice = (serviceMapping != null && serviceMapping.getVideoCallPrice() != null && serviceMapping.getVideoCallPrice() > 0)
                ? serviceMapping.getVideoCallPrice()
                : null;
        Double voicePrice = (serviceMapping != null && serviceMapping.getVoiceCallPrice() != null && serviceMapping.getVoiceCallPrice() > 0)
                ? serviceMapping.getVoiceCallPrice()
                : null;

        return DoctorDetailsDTO.builder()
                .id(doctor.getId())
                .name(doctor.getFirstName() + " " + doctor.getLastName())
                .avatar(doctor.getAvatar())
                .experience(doctor.getDoctorAbout() != null ? doctor.getDoctorAbout().getExp() : null)
                .languages(doctor.getDoctorAbout() != null ? doctor.getDoctorAbout().getLanguage() : null)
                .about(doctor.getDoctorAbout() != null ? doctor.getDoctorAbout().getAbout() : doctor.getEmail())
                .specializations(doctor.getDoctorSpecializations().stream()
                        .map(s -> s.getSpecialization().getName())
                        .collect(Collectors.toList()))
                .education(doctor.getDoctorEducations().stream()
                        .map(e -> {
                            StringBuilder sb = new StringBuilder();
                            if (e.getDegree() != null && !e.getDegree().trim().isEmpty()) {
                                sb.append(e.getDegree().trim());
                            }
                            if (e.getCourse() != null && !e.getCourse().trim().isEmpty() && !e.getCourse().trim().equalsIgnoreCase("null")) {
                                sb.append(" (").append(e.getCourse().trim()).append(")");
                            }
                            if (e.getInstitute() != null && !e.getInstitute().trim().isEmpty() && !e.getInstitute().trim().equalsIgnoreCase("null")) {
                                if (sb.length() > 0) sb.append(" from ");
                                sb.append(e.getInstitute().trim());
                            }
                            return sb.toString().trim();
                        })
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toList()))
                .videoCallPrice(videoPrice)
                .voiceCallPrice(voicePrice)
                .reviews(reviewsCount)
                .rating(avgRating)
                .build();
    }

    @Transactional(readOnly = true)
    public List<DoctorAvailabilityDTO> getDoctorAvailability(Long doctorId) {
        return getDoctorAvailability(doctorId, false);
    }

    @Transactional(readOnly = true)
    public List<DoctorAvailabilityDTO> getDoctorAvailability(Long doctorId, boolean includeTesters) {
        if (!includeTesters) {
            DoctorEntity doctor = doctorRepository.findById(doctorId).orElse(null);
            if (doctor != null && Boolean.TRUE.equals(doctor.getIsTester())) {
                return Collections.emptyList();
            }
        }
        List<DoctorTimeslotEntity> timeslots = doctorTimeslotRepository.findActiveTimeslotsByDoctorIdWithDays(doctorId);
        Map<Long, DoctorAvailabilityDTO> availabilityMap = new LinkedHashMap<>();
        DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("h:mm a");

        int slotDurationMinutes = 60;
        List<DoctorSlotTimingEntity> timings = doctorSlotTimingRepository.findAll();
        if (!timings.isEmpty() && timings.get(0).getSlotTime() != null) {
            slotDurationMinutes = timings.get(0).getSlotTime();
        }

        Map<Long, Set<LocalTime>> dayAddedTimes = new HashMap<>(); // To deduplicate slots for each day

        for (DoctorTimeslotEntity slot : timeslots) {
            Long dayId = slot.getDay().getId();
            DoctorAvailabilityDTO dto = availabilityMap.computeIfAbsent(dayId, k -> 
                DoctorAvailabilityDTO.builder()
                    .dayId(slot.getDay().getId())
                    .dayName(slot.getDay().getDayName())
                    .shortName(slot.getDay().getShortName())
                    .slots(new ArrayList<>())
                    .build()
            );

            Set<LocalTime> addedTimes = dayAddedTimes.computeIfAbsent(dayId, k -> new HashSet<>());

            LocalTime current = slot.getStartTime();
            LocalTime end = slot.getEndTime();
            int endMins = end.getHour() * 60 + end.getMinute();
            if (endMins == 0) endMins = 1440; // Treat 00:00 as 24:00

            while (true) {
                LocalTime nextTime = current.plusMinutes(slotDurationMinutes);
                int nextMins = nextTime.getHour() * 60 + nextTime.getMinute();
                // If the next time wrapped around (e.g. 23:50 -> 00:40), it crosses midnight.
                // Or if it simply exceeds endMins.
                int currentMins = current.getHour() * 60 + current.getMinute();
                int effectiveNextMins = nextMins;
                if (effectiveNextMins < currentMins && effectiveNextMins == 0) {
                     effectiveNextMins = 1440; // Exactly midnight wrap
                }

                if (effectiveNextMins > endMins || (effectiveNextMins < currentMins && effectiveNextMins != 1440)) {
                    break;
                }

                if (!addedTimes.contains(current)) {
                    dto.getSlots().add(DoctorAvailabilityDTO.TimeSlotDTO.builder()
                            .time(current.format(timeFormatter).toLowerCase())
                            .period(getPeriodOfDay(current))
                            .timeSlot(current.format(timeFormatter).toUpperCase() + " - " + nextTime.format(timeFormatter).toUpperCase())
                            .build());
                    addedTimes.add(current);
                }
                current = nextTime;
            }
        }

        return new ArrayList<>(availabilityMap.values());
    }

    private String getPeriodOfDay(LocalTime time) {
        int hour = time.getHour();
        if (hour >= 5 && hour < 12) return "Morning";
        if (hour >= 12 && hour < 17) return "Afternoon";
        if (hour >= 17 && hour < 21) return "Evening";
        return "Night";
    }

    private LocalTime parseEndTimeFromSlot(String timeSlot, LocalTime defaultEndTime) {
        try {
            if (timeSlot == null || !timeSlot.contains("-")) return defaultEndTime;
            String endPart = timeSlot.split("-")[1].trim().toUpperCase();
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
            return LocalTime.parse(endPart, formatter);
        } catch (Exception e) {
            return defaultEndTime;
        }
    }

    @Transactional
    public void addDoctorReview(AddDoctorReviewDTO reviewDto, Long userId) {
        List<DoctorReviewEntity> existingReviews = doctorReviewRepository.findByDoctorIdAndUserId(reviewDto.getDoctorId(), userId);
        
        DoctorReviewEntity review;
        if (!existingReviews.isEmpty()) {
            review = existingReviews.get(0);
            review.setRating(reviewDto.getRating());
            review.setReviewText(reviewDto.getText());
        } else {
            review = DoctorReviewEntity.builder()
                    .doctorId(reviewDto.getDoctorId())
                    .userId(userId)
                    .rating(reviewDto.getRating())
                    .reviewText(reviewDto.getText())
                    .status(1)
                    .build();
        }

        doctorReviewRepository.save(review);
    }

    @Transactional(readOnly = true)
    public List<DoctorReviewDTO> getDoctorReviews(Long doctorId) {
        Specification<DoctorReviewEntity> spec = Specification.where(DoctorReviewSpecification.hasDoctorId(doctorId))
                .and(DoctorReviewSpecification.isActive());
        
        return doctorReviewRepository.findAll(spec).stream()
                .map(review -> {
                    UserEntity user = review.getUser();
                    if (user == null && review.getUserId() != null) {
                        user = userRepository.findById(review.getUserId()).orElse(null);
                    }

                    String name = null;
                    String avatar = null;

                    if (user != null) {
                        String first = user.getFirstName() != null ? user.getFirstName().trim() : "";
                        String last = user.getLastName() != null ? user.getLastName().trim() : "";
                        String fullName = (first + " " + last).trim();

                        if (!fullName.isEmpty()) {
                            name = fullName;
                        } else if (user.getUsername() != null && !user.getUsername().trim().isEmpty() && !user.getUsername().startsWith("goodmoodUser+")) {
                            name = user.getUsername().trim();
                        }
                        avatar = user.getAvatar();
                    }

                    if (name == null || name.isEmpty()) {
                        name = "User " + (review.getUserId() != null ? review.getUserId() : "");
                    }

                    return DoctorReviewDTO.builder()
                            .id(review.getId())
                            .userId(review.getUserId())
                            .userName(name)
                            .userAvatar(avatar)
                            .rating(review.getRating())
                            .text(review.getReviewText())
                            .date(review.getCreatedAt() != null ? review.getCreatedAt().format(DateTimeFormatter.ofPattern("MMM dd, yyyy")) : null)
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public DoctorPackageDTO getDoctorPackages(Long doctorId, Long supportId) {
        return getDoctorPackages(doctorId, supportId, false);
    }

    @Transactional(readOnly = true)
    public DoctorPackageDTO getDoctorPackages(Long doctorId, Long supportId, boolean includeTesters) {
        DoctorEntity doctor = doctorRepository.findActiveDoctorByIdWithDetails(doctorId);
        if (doctor == null || (!includeTesters && Boolean.TRUE.equals(doctor.getIsTester()))) {
            throw new RuntimeException("Doctor not found");
        }

        int standardSlotMinutes = 60;
        List<DoctorSlotTimingEntity> timings = doctorSlotTimingRepository.findAll();
        if (!timings.isEmpty() && timings.get(0).getSlotTime() != null) {
            standardSlotMinutes = timings.get(0).getSlotTime();
        }

        List<DoctorPackageDTO.DurationDTO> durations = new ArrayList<>();
        durations.add(DoctorPackageDTO.DurationDTO.builder()
                .id(1L)
                .minutes(standardSlotMinutes)
                .formattedLabel(standardSlotMinutes + " minutes")
                .build());

        DoctorServiceEntity serviceMapping = resolveServiceMapping(doctor, supportId);

        double videoPrice = 0;
        double voicePrice = 0;
        int duration = standardSlotMinutes;

        if (serviceMapping != null) {
            videoPrice = serviceMapping.getVideoCallPrice() != null ? serviceMapping.getVideoCallPrice() : 0.0;
            voicePrice = serviceMapping.getVoiceCallPrice() != null ? serviceMapping.getVoiceCallPrice() : 0.0;
            if (serviceMapping.getDuration() != null && serviceMapping.getDuration() > 0) {
                duration = serviceMapping.getDuration();
                durations.clear();
                durations.add(DoctorPackageDTO.DurationDTO.builder()
                        .id(1L)
                        .minutes(duration)
                        .formattedLabel(duration + " minutes")
                        .build());
            }
        }

        List<DoctorPackageDTO.PackageDTO> packages = new ArrayList<>();
        List<ContractTypeEntity> contractTypes = contractTypeRepository.findByStatus(1);
        
        String doctorDisplayName = doctorRepository.findById(doctorId).map(d -> {
            String fullName = ((d.getFirstName() != null ? d.getFirstName() : "") + " " + (d.getLastName() != null ? d.getLastName() : "")).trim();
            if (fullName.isEmpty()) return "Doctor";
            return fullName.toLowerCase().startsWith("dr") ? fullName : "Dr. " + fullName;
        }).orElse("Doctor");

        for (ContractTypeEntity type : contractTypes) {
            double basePrice = type.getName().toLowerCase().contains("video") ? videoPrice : voicePrice;
            if (basePrice <= 0.0) {
                continue;
            }
            packages.add(DoctorPackageDTO.PackageDTO.builder()
                .typeId(type.getId())
                .typeName(type.getName())
                .description(type.getName() + " with " + doctorDisplayName)
                .basePrice(basePrice)
                .pricePerMin(duration > 0 ? basePrice / duration : 0)
                .standardDuration(duration)
                .build());
        }

        return DoctorPackageDTO.builder()
            .doctorId(doctorId)
            .durations(durations)
            .packages(packages)
            .build();
    }

    @Transactional
    public Map<String, Object> bookAppointment(BookAppointmentDTO dto) {
        DoctorEntity doctor = doctorRepository.findActiveDoctorByIdWithDetails(dto.getDoctorId());
        if (doctor == null) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("success", false);
            err.put("message", "This expert is currently unavailable.");
            return err;
        }

        DoctorServiceEntity serviceMapping = resolveServiceMapping(doctor, dto.getSupportId());
        Double requiredPrice = null;
        if (serviceMapping != null) {
            if (dto.getCalltype() != null && dto.getCalltype() == 1L) {
                requiredPrice = serviceMapping.getVideoCallPrice();
            } else if (dto.getCalltype() != null) {
                requiredPrice = serviceMapping.getVoiceCallPrice();
            } else {
                double vp = serviceMapping.getVideoCallPrice() != null ? serviceMapping.getVideoCallPrice() : 0.0;
                double ap = serviceMapping.getVoiceCallPrice() != null ? serviceMapping.getVoiceCallPrice() : 0.0;
                requiredPrice = Math.max(vp, ap);
            }
        }
        if (serviceMapping == null || requiredPrice == null || requiredPrice <= 0.0) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("success", false);
            err.put("message", "This expert has not configured consultation pricing yet and cannot be booked right now.");
            return err;
        }

        int slotDuration = 60;
        List<DoctorSlotTimingEntity> timings = doctorSlotTimingRepository.findAll();
        if (!timings.isEmpty() && timings.get(0).getSlotTime() != null) {
            slotDuration = timings.get(0).getSlotTime();
        }

        LocalTime startTime = dto.getTimeonly();
        LocalTime endTime = parseEndTimeFromSlot(dto.getTimeSlot(), startTime.plusMinutes(slotDuration));

        // Validate that the requested slot is actually within the doctor's active schedule
        String dayName = dto.getDate().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        List<DoctorTimeslotEntity> schedule = doctorTimeslotRepository.findActiveTimeslotsByDoctorIdAndDayName(dto.getDoctorId(), dayName);
        
        boolean isValidSlot = false;
        final int finalSlotDuration = slotDuration;
        for (DoctorTimeslotEntity slot : schedule) {
            LocalTime current = slot.getStartTime();
            int endMins = slot.getEndTime().getHour() * 60 + slot.getEndTime().getMinute();
            if (endMins == 0) endMins = 1440; // 00:00:00 end time represents midnight (24:00 / 1440 mins)

            while (true) {
                int currentMins = current.getHour() * 60 + current.getMinute();
                if (currentMins + finalSlotDuration > endMins) {
                    break;
                }
                if (current.equals(startTime)) {
                    isValidSlot = true;
                    break;
                }
                current = current.plusMinutes(finalSlotDuration);
            }
            if (isValidSlot) break;
        }

        if (!isValidSlot) {
            return getAvailabilityResponse(dto, "This doctor is not available at the requested time.");
        }

        // Check for doctor overlap
        List<DoctorAppointmentEntity> doctorBooked = doctorAppointmentRepository.findByDoctorIdAndDateAndStatus(dto.getDoctorId(), dto.getDate(), 1L);
        for (DoctorAppointmentEntity appt : doctorBooked) {
            LocalTime apptStart = appt.getTimeonly();
            LocalTime apptEnd = parseEndTimeFromSlot(appt.getTimeSlot(), apptStart.plusMinutes(slotDuration));
            if (startTime.isBefore(apptEnd) && endTime.isAfter(apptStart)) {
                // If it is the SAME user who booked this exact slot and it's not yet completed/paid, resume it!
                if (appt.getUserId().equals(dto.getUserId()) && apptStart.equals(startTime) && (appt.getIsComplete() == null || appt.getIsComplete() == 0)) {
                    boolean isAlreadyPaid = transactionRepository.findByAppointmentId(appt.getId())
                            .stream()
                            .anyMatch(t -> "SUCCESS".equalsIgnoreCase(t.getTransactionStatus()) || (t.getIsPaid() != null && t.getIsPaid() == 1));
                    if (!isAlreadyPaid) {
                        Map<String, Object> response = new LinkedHashMap<>();
                        response.put("success", true);
                        response.put("message", "Appointment slot resumed for payment");
                        response.put("data", Map.of(
                            "id", appt.getId(),
                            "appointmentId", appt.getId()
                        ));
                        return response;
                    }
                }
                return getAvailabilityResponse(dto, "The doctor is already booked for this slot.");
            }
        }

        // Check for user overlap
        List<DoctorAppointmentEntity> userBooked = doctorAppointmentRepository.findByUserIdAndDateAndStatus(dto.getUserId(), dto.getDate(), 1L);
        for (DoctorAppointmentEntity appt : userBooked) {
            LocalTime apptStart = appt.getTimeonly();
            LocalTime apptEnd = parseEndTimeFromSlot(appt.getTimeSlot(), apptStart.plusMinutes(slotDuration));
            if (startTime.isBefore(apptEnd) && endTime.isAfter(apptStart)) {
                if (appt.getId() != null && appt.getDoctorId().equals(dto.getDoctorId()) && apptStart.equals(startTime) && (appt.getIsComplete() == null || appt.getIsComplete() == 0)) {
                    boolean isAlreadyPaid = transactionRepository.findByAppointmentId(appt.getId())
                            .stream()
                            .anyMatch(t -> "SUCCESS".equalsIgnoreCase(t.getTransactionStatus()) || (t.getIsPaid() != null && t.getIsPaid() == 1));
                    if (!isAlreadyPaid) {
                        Map<String, Object> response = new LinkedHashMap<>();
                        response.put("success", true);
                        response.put("message", "Appointment slot resumed for payment");
                        response.put("data", Map.of(
                            "id", appt.getId(),
                            "appointmentId", appt.getId()
                        ));
                        return response;
                    }
                }
                return getAvailabilityResponse(dto, "You already have another appointment at this same time.");
            }
        }

        // Reuse this user's existing pending-payment (status = 0L) draft for the same doctor, date & time if present
        List<DoctorAppointmentEntity> pendingDrafts = doctorAppointmentRepository.findByUserIdAndDateAndStatus(dto.getUserId(), dto.getDate(), 0L);
        for (DoctorAppointmentEntity pending : pendingDrafts) {
            if (pending.getDoctorId().equals(dto.getDoctorId()) && pending.getTimeonly().equals(startTime)) {
                pending.setTimeSlot(dto.getTimeSlot());
                pending.setCalltype(dto.getCalltype());
                pending.setSupportId(dto.getSupportId());
                doctorAppointmentRepository.save(pending);

                appointmentPatientRepository.findByAppointmentId(pending.getId()).ifPresentOrElse(
                        patient -> {
                            patient.setBookingFor(dto.getBookingFor());
                            patient.setGender(dto.getGender());
                            patient.setAge(dto.getAge());
                            patient.setProblem(dto.getProblem());
                            appointmentPatientRepository.save(patient);
                        },
                        () -> appointmentPatientRepository.save(AppointmentPatientEntity.builder()
                                .appointmentId(pending.getId())
                                .bookingFor(dto.getBookingFor())
                                .gender(dto.getGender())
                                .age(dto.getAge())
                                .problem(dto.getProblem())
                                .build())
                );

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("success", true);
                response.put("message", "Appointment slot prepared for payment");
                response.put("data", Map.of(
                    "id", pending.getId(),
                    "appointmentId", pending.getId()
                ));
                return response;
            }
        }

        // Save with status = 0L (Pending Payment); status becomes 1L only after payment verification succeeds
        DoctorAppointmentEntity appointment = DoctorAppointmentEntity.builder()
                .doctorId(dto.getDoctorId())
                .userId(dto.getUserId())
                .date(dto.getDate())
                .timeSlot(dto.getTimeSlot())
                .timeonly(dto.getTimeonly())
                .calltype(dto.getCalltype())
                .supportId(dto.getSupportId())
                .status(0L)
                .reserve(0L)
                .build();
        
        appointment = doctorAppointmentRepository.save(appointment);
        
        // Save patient details
        AppointmentPatientEntity patient = AppointmentPatientEntity.builder()
                .appointmentId(appointment.getId())
                .bookingFor(dto.getBookingFor())
                .gender(dto.getGender())
                .age(dto.getAge())
                .problem(dto.getProblem())
                .build();
        appointmentPatientRepository.save(patient);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("message", "Appointment slot prepared for payment");
        response.put("data", Map.of(
            "id", appointment.getId(),
            "appointmentId", appointment.getId()
        ));
        return response;
    }

    @Transactional
    public void cancelPendingAppointment(Long appointmentId, Long userId) {
        if (appointmentId == null || userId == null) return;
        DoctorAppointmentEntity appointment = doctorAppointmentRepository.findById(appointmentId).orElse(null);
        if (appointment == null || !appointment.getUserId().equals(userId)) {
            return;
        }
        // Only clean up unpaid pending-payment appointments (status == 0L)
        if (appointment.getStatus() == null || appointment.getStatus() == 0L) {
            List<resume.miles.payment.entity.TransactionEntity> txns = transactionRepository.findByAppointmentId(appointmentId);
            boolean hasPaidTxn = txns.stream().anyMatch(t ->
                    "SUCCESS".equalsIgnoreCase(t.getTransactionStatus()) || (t.getIsPaid() != null && t.getIsPaid() == 1));
            if (hasPaidTxn) {
                return;
            }
            if (!txns.isEmpty()) {
                transactionRepository.deleteAll(txns);
            }
            appointmentPatientRepository.findByAppointmentId(appointmentId)
                    .ifPresent(appointmentPatientRepository::delete);
            doctorAppointmentRepository.delete(appointment);
        }
    }

    private String formatDoctorSpecializations(DoctorEntity doctor) {
        if (doctor == null || doctor.getDoctorSpecializations() == null || doctor.getDoctorSpecializations().isEmpty()) {
            return "Therapist";
        }
        String joined = doctor.getDoctorSpecializations().stream()
                .map(ds -> ds.getSpecialization() != null ? ds.getSpecialization().getName() : null)
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .collect(Collectors.joining(", "));
        return joined.isEmpty() ? "Therapist" : joined;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getUserAppointments(Long userId, boolean upcoming, int page, int size) {
        LocalDate today = LocalDate.now();
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(page, size);
        org.springframework.data.domain.Page<DoctorAppointmentEntity> appointmentPage;
        List<DoctorAppointmentEntity> appointments;
        
        if (upcoming) {
            // Upcoming: Date is today or later AND not complete
            appointmentPage = doctorAppointmentRepository.findUpcomingAppointments(userId, today, 0, 1L, pageable);
        } else {
            // Completed: Either explicitly marked as complete OR the date is in the past
            appointmentPage = doctorAppointmentRepository.findCompletedAppointments(userId, today, 1, 0, 1L, pageable);
        }

        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH);

        List<UserAppointmentDTO> dtoList = appointmentPage.getContent().stream().map(appt -> {
            DoctorEntity doctor = doctorRepository.findById(appt.getDoctorId()).orElse(null);
            String docName = doctor != null ? doctor.getFirstName() + " " + doctor.getLastName() : "Unknown Doctor";
            String docAvatar = doctor != null ? doctor.getAvatar() : null;
            String spec = formatDoctorSpecializations(doctor);

            return UserAppointmentDTO.builder()
                .id(appt.getId())
                .doctorId(appt.getDoctorId())
                .doctorName(docName)
                .doctorAvatar(docAvatar)
                .specialization(spec)
                .date(appt.getDate().format(dateFormatter))
                .timeSlot(appt.getTimeSlot())
                .callType(appt.getCalltype())
                .supportId(appt.getSupportId())
                .build();
        }).collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", dtoList);
        result.put("currentPage", appointmentPage.getNumber());
        result.put("totalElements", appointmentPage.getTotalElements());
        result.put("totalPages", appointmentPage.getTotalPages());
        return result;
    }

    @Transactional(readOnly = true)
    public List<UserAppointmentDTO> getAllUserAppointments(Long userId) {
        List<DoctorAppointmentEntity> appointments = doctorAppointmentRepository.findByUserIdAndStatusOrderByDateDescTimeonlyDesc(userId, 1L);

        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH);

        return appointments.stream().map(appt -> {
            DoctorEntity doctor = doctorRepository.findById(appt.getDoctorId()).orElse(null);
            String docName = doctor != null ? doctor.getFirstName() + " " + doctor.getLastName() : "Unknown Doctor";
            String docAvatar = doctor != null ? doctor.getAvatar() : null;
            String spec = formatDoctorSpecializations(doctor);

            return UserAppointmentDTO.builder()
                .id(appt.getId())
                .doctorId(appt.getDoctorId())
                .doctorName(docName)
                .doctorAvatar(docAvatar)
                .specialization(spec)
                .date(appt.getDate().format(dateFormatter))
                .timeSlot(appt.getTimeSlot())
                .callType(appt.getCalltype())
                .supportId(appt.getSupportId())
                .build();
        }).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public AppointmentDetailsDTO getAppointmentDetails(Long appointmentId) {
        DoctorAppointmentEntity appt = doctorAppointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Appointment not found"));
        
        DoctorEntity doctor = doctorRepository.findActiveDoctorByIdWithDetails(appt.getDoctorId());
        if (doctor == null) throw new RuntimeException("Doctor not found");
        
        AppointmentPatientEntity patientInfo = appointmentPatientRepository.findByAppointmentId(appointmentId)
                .orElse(new AppointmentPatientEntity());
        
        UserEntity user = userRepository.findById(appt.getUserId())
                .orElseThrow(() -> new RuntimeException("User not found"));
                
        String patientFullName = "";
        if ("Self".equalsIgnoreCase(patientInfo.getBookingFor())) {
            patientFullName = (user.getFirstName() != null ? user.getFirstName() : "") + " " + (user.getLastName() != null ? user.getLastName() : "");
        } else {
            // For now, if someone else, use the user's name as we don't have a patient name field yet.
            patientFullName = (user.getFirstName() != null ? user.getFirstName() : "") + " " + (user.getLastName() != null ? user.getLastName() : "");
        }

        // Format Date: March 23, 2025
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);
        String formattedDate = (appt.getDate() != null) ? appt.getDate().format(dateFormatter) : "";
        
        // Format Time: 10:00 - 10:50 (50 minutes)
        int duration = 60;
        List<DoctorSlotTimingEntity> timings = doctorSlotTimingRepository.findAll();
        if (!timings.isEmpty() && timings.get(0).getSlotTime() != null) {
            duration = timings.get(0).getSlotTime();
        }
        
        LocalTime startTime = appt.getTimeonly();
        LocalTime endTime = parseEndTimeFromSlot(appt.getTimeSlot(), startTime.plusMinutes(duration));
        
        DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm");
        String formattedTime = startTime.format(timeFormatter) + " - " + endTime.format(timeFormatter) + " (" + duration + " minutes)";
        
        // Doctor details
        String specialization = doctor.getDoctorSpecializations().stream()
                .findFirst()
                .map(s -> s.getSpecialization().getName())
                .orElse("Therapist");
                
        Integer exp = (doctor.getDoctorAbout() != null) ? doctor.getDoctorAbout().getExp() : 0;
        
        // Package Info
        DoctorServiceEntity service = resolveServiceMapping(doctor, appt.getSupportId());

        String callCategory = "Consultation";
        Double price = 0.0;
        if (service != null) {
            SupportCategoryEntity cat = supportCategoryRepository.findById(service.getSupportCategoryId()).orElse(null);
            if (cat != null) callCategory = cat.getName();
            price = (appt.getCalltype() != null && appt.getCalltype() == 1) ? service.getVideoCallPrice() : service.getVoiceCallPrice();
        }

        return AppointmentDetailsDTO.builder()
                .doctorId(doctor.getId())
                .doctorName(doctor.getFirstName() + " " + doctor.getLastName())
                .doctorAvatar(doctor.getAvatar())
                .doctorSpecialization(specialization)
                .doctorExperience(exp)
                .appointmentId(appt.getId())
                .date(formattedDate)
                .timeSlot(formattedTime)
                .bookingFor(patientInfo.getBookingFor())
                .supportId(appt.getSupportId())
                .patientFullName(patientFullName.trim())
                .patientGender(patientInfo.getGender())
                .patientAge(patientInfo.getAge() != null ? patientInfo.getAge() + " Years" : "")
                .patientProblem(patientInfo.getProblem())
                .callType(appt.getCalltype() != null && appt.getCalltype() == 1 ? "Video Call" : "Voice Call")
                .callCategory(callCategory)
                .price(price)
                .paymentStatus(appt.getStatus() == 1 ? "Paid" : "Unpaid")
                .build();
    }

    @Transactional
    public void completeAppointment(Long appointmentId) {
        DoctorAppointmentEntity appointment = doctorAppointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Appointment not found with ID: " + appointmentId));
        appointment.setIsComplete(1);
        doctorAppointmentRepository.save(appointment);
    }

    private Map<String, Object> getAvailabilityResponse(BookAppointmentDTO dto, String message) {
        List<DoctorAvailabilityDTO.TimeSlotDTO> availableSlots = findAvailableSlotsForDate(dto.getDoctorId(), dto.getDate());
        String resultMessage = message;
        LocalDate searchDate = dto.getDate();

        if (availableSlots.isEmpty()) {
            for (int i = 1; i <= 7; i++) {
                searchDate = dto.getDate().plusDays(i);
                availableSlots = findAvailableSlotsForDate(dto.getDoctorId(), searchDate);
                if (!availableSlots.isEmpty()) {
                    resultMessage += " No slots available for " + dto.getDate() + ". Next available slots for " + searchDate;
                    break;
                }
            }
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", false);
        response.put("message", resultMessage);
        
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("availableSlots", availableSlots);
        data.put("availableDate", searchDate);
        response.put("data", data);

        return response;
    }

    private List<DoctorAvailabilityDTO.TimeSlotDTO> findAvailableSlotsForDate(Long doctorId, LocalDate date) {
        String dayName = date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        List<DoctorTimeslotEntity> schedule = doctorTimeslotRepository.findActiveTimeslotsByDoctorIdAndDayName(doctorId, dayName);
        
        if (schedule.isEmpty()) return new ArrayList<>();

        List<DoctorAppointmentEntity> booked = doctorAppointmentRepository.findByDoctorIdAndDateAndStatus(doctorId, date, 1L);
        List<LocalTime> bookedTimes = booked.stream().map(DoctorAppointmentEntity::getTimeonly).collect(Collectors.toList());

        Set<LocalTime> slotTimes = new LinkedHashSet<>();
        DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("h:mm a");

        int slotDurationMinutes = 60;
        List<DoctorSlotTimingEntity> timings = doctorSlotTimingRepository.findAll();
        if (!timings.isEmpty() && timings.get(0).getSlotTime() != null) {
            slotDurationMinutes = timings.get(0).getSlotTime();
        }
        final int finalSlotDuration = slotDurationMinutes;

        for (DoctorTimeslotEntity slot : schedule) {
            LocalTime current = slot.getStartTime();
            LocalTime end = slot.getEndTime();
            int endMins = end.getHour() * 60 + end.getMinute();
            if (endMins == 0) endMins = 1440; // 00:00 represents midnight (24:00 / 1440 mins)

            while (true) {
                int currentMins = current.getHour() * 60 + current.getMinute();
                if (currentMins + finalSlotDuration > endMins) {
                    break;
                }
                LocalTime nextStartTime = current.plusMinutes(finalSlotDuration);
                boolean overlapped = false;
                for (DoctorAppointmentEntity appt : booked) {
                    LocalTime apptStart = appt.getTimeonly();
                    LocalTime apptEnd = parseEndTimeFromSlot(appt.getTimeSlot(), apptStart.plusMinutes(finalSlotDuration));
                    if (current.isBefore(apptEnd) && nextStartTime.isAfter(apptStart)) {
                        overlapped = true;
                        break;
                    }
                }
                
                if (!overlapped) {
                    slotTimes.add(current);
                }
                current = nextStartTime;
            }
        }

        return slotTimes.stream()
            .map(t -> {
                LocalTime stEnd = t.plusMinutes(finalSlotDuration);
                return DoctorAvailabilityDTO.TimeSlotDTO.builder()
                    .time(t.format(timeFormatter).toLowerCase())
                    .period(getPeriodOfDay(t))
                    .timeSlot(t.format(timeFormatter).toUpperCase() + " - " + stEnd.format(timeFormatter).toUpperCase())
                    .build();
            })
            .collect(Collectors.toList());
    }
}
