package resume.miles.userregister.service;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resume.miles.userregister.dto.UserDto;
import resume.miles.userregister.dto.UserProfileDTO;
import resume.miles.userregister.entity.UserEntity;
import resume.miles.userregister.mapper.UserMapper;
import resume.miles.userregister.repository.UserRepository;


@Service
public class UserService {

     public final UserRepository doctorRepository;

     public final OtpService otpService;

     private final FileService fileService;
     private final Msg91Service msg91Service;
     private final EmailService emailService;

     @Value("${msg.otp.return-in-response:false}")
     private boolean returnOtpInResponse;

     

     public UserService(UserRepository doctorRepository, OtpService otpService, FileService fileService,Msg91Service msg91Service, EmailService emailService){
        this.doctorRepository = doctorRepository;
        this.otpService = otpService;
        this.fileService = fileService;
        this.msg91Service = msg91Service;
        this.emailService = emailService;
     }

     @Transactional
     public String updateAvatar(Long userId, org.springframework.web.multipart.MultipartFile file) {
         return updateAvatar(userId, file, null, null, null, null);
     }

     @Transactional
     public String updateAvatar(Long userId, org.springframework.web.multipart.MultipartFile file, Integer cropX, Integer cropY, Integer cropWidth, Integer cropHeight) {
         UserEntity user = doctorRepository.findById(userId)
                 .orElseThrow(() -> new RuntimeException("User not found"));
         
         String avatarUrl = fileService.storeFile(file, cropX, cropY, cropWidth, cropHeight);
         user.setAvatar(avatarUrl);
         doctorRepository.save(user);
         return avatarUrl;
     }

     @Transactional
     public String updateAvatarBase64(Long userId, String base64Data, String fileName, Integer cropX, Integer cropY, Integer cropWidth, Integer cropHeight) {
         UserEntity user = doctorRepository.findById(userId)
                 .orElseThrow(() -> new RuntimeException("User not found"));
         
         String avatarUrl = fileService.storeBase64(base64Data, fileName, cropX, cropY, cropWidth, cropHeight);
         user.setAvatar(avatarUrl);
         doctorRepository.save(user);
         return avatarUrl;
     }

     @Transactional(readOnly = true)
     public String getAvatar(Long userId) {
         UserEntity user = doctorRepository.findById(userId)
                 .orElseThrow(() -> new RuntimeException("User not found"));
         return user.getAvatar();
     }

     @Transactional
     public void updateTesterStatus(Long userId, Boolean isTester) {
         UserEntity user = doctorRepository.findById(userId)
                 .orElseThrow(() -> new RuntimeException("User not found"));
         user.setIsTester(Boolean.TRUE.equals(isTester));
         doctorRepository.save(user);
     }

     @Transactional
     public void updateTesterStatusByMobile(String mobile, Boolean isTester) {
         UserEntity user = doctorRepository.findByMobile(mobile)
                 .orElseThrow(() -> new RuntimeException("User not found with mobile: " + mobile));
         user.setIsTester(Boolean.TRUE.equals(isTester));
         doctorRepository.save(user);
     }

     public Map<String, Object> register(String mobile){
        
        UserEntity doctorData = doctorRepository.findByMobile(mobile)
            .orElseGet(() -> {
                UserEntity doctorDataSave = UserMapper.toEntity(mobile);
                return doctorRepository.save(doctorDataSave);
        });
        Long id = doctorData.getId();
        Integer otp = otpService.otpGenerate(id);
        if (!Boolean.TRUE.equals(doctorData.getIsTester())) {
            msg91Service.sendCustomOtp(mobile, otp);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("message", "Otp send");
        if (returnOtpInResponse || Boolean.TRUE.equals(doctorData.getIsTester())) {
            result.put("otp", otp);
        }
        return result;
     }

     public Map<String, Object> resendOtp(Long id) {
        UserEntity user = doctorRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Id not found " + id));
        Integer otp = otpService.otpGenerate(id);
        if (!Boolean.TRUE.equals(user.getIsTester())) {
            msg91Service.sendCustomOtp(user.getMobile(), otp);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", "Otp send");
        if (returnOtpInResponse || Boolean.TRUE.equals(user.getIsTester())) {
            result.put("otp", otp);
        }
        return result;
     }

     @Transactional
     public String profile(UserProfileDTO doctorProfileDTO,Long id){
        UserEntity doctorEntityData = doctorRepository.findById(id).orElseThrow(()->new RuntimeException("no doctor found"));
        if(doctorProfileDTO.getFirstName() != null){
            doctorEntityData.setFirstName(doctorProfileDTO.getFirstName());
        }
        if(doctorProfileDTO.getLastName() != null){
            doctorEntityData.setLastName(doctorProfileDTO.getLastName());
        }
        if(doctorProfileDTO.getGender()!=null){
            doctorEntityData.setGender(doctorProfileDTO.getGender());
        }
        // if(doctorProfileDTO.getMobile()!=null){
        //     doctorEntityData.setMobile(doctorProfileDTO.getMobile());
        // }
        if(doctorProfileDTO.getEmail() != null){
            doctorEntityData.setEmail(doctorProfileDTO.getEmail());
        }
        if(doctorProfileDTO.getDate_of_birth() != null){
            doctorEntityData.setDateOfBirth(doctorProfileDTO.getDate_of_birth());
        }
     
        return "update successfully";
     }

     
    //  public UserDto profileList(Long id){
    //     UserEntity doctor = doctorRepository.findOne(DoctorSpecification.byIdWithDetails(id)).orElseThrow(()-> new RuntimeException("invalid id"));
    //     UserDto data = UserMapper.toProfileDto(doctor);
    //     return data;
    //  }

     @Transactional(readOnly = true)
     public UserProfileDTO getProfile(Long id){
        UserEntity entity=doctorRepository.findById(id)
        .orElseThrow(() -> new RuntimeException("User not found"));
        return UserMapper.toProfileDto(entity);
     }

     @Transactional
     public void updateFcmToken(Long userId, String fcmToken) {
         UserEntity user = doctorRepository.findById(userId)
                 .orElseThrow(() -> new RuntimeException("User not found"));
         user.setFcmToken(fcmToken);
         doctorRepository.save(user);
     }
    public String sendEmailVerification(Long doctorId, String email) {
         UserEntity doc = doctorRepository.findById(doctorId)
                 .orElseThrow(() -> new RuntimeException("User not found"));
         if (email == null || email.isEmpty()) {
             throw new RuntimeException("Please provide an email address");
         }
         doc.setEmail(email);
         doctorRepository.save(doc);

         Integer otp = otpService.generateEmailOtp(doctorId);
         if (!Boolean.TRUE.equals(doc.getIsTester())) {
             emailService.sendOtpEmail(email, otp);
         }
         return "OTP sent successfully to your email.";
     }

     public String verifyEmail(Long doctorId, Integer otp) {
         otpService.verifyEmailOtp(doctorId, otp);
         return "Email verified successfully.";
     }
}
