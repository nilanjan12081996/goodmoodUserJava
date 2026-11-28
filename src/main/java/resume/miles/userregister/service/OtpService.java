package resume.miles.userregister.service;

import java.time.LocalDateTime;
import java.util.Random;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resume.miles.userregister.dto.UserDto;
import resume.miles.userregister.entity.UserEntity;
import resume.miles.userregister.mapper.UserMapper;
import resume.miles.userregister.repository.UserRepository;

@Service
public class OtpService {
    public final UserRepository doctorRepository;

     public OtpService(UserRepository doctorRepository){
        this.doctorRepository = doctorRepository;
     }

     @Transactional
     public Integer otpGenerate(Long id){
        UserEntity user = doctorRepository.findById(id).orElse(null);
        if (user != null && Boolean.TRUE.equals(user.getIsTester())) {
            LocalDateTime time = LocalDateTime.now().plusMinutes(60);
            doctorRepository.updateOtp(id, 0, time);
            return 0;
        }
        Integer otp = new Random().nextInt(900000) + 100000;
        LocalDateTime time = LocalDateTime.now().plusMinutes(5);
        doctorRepository.updateOtp(id,otp,time);
        return otp;
     }
     public boolean check(Long id){
         doctorRepository.findById(id).orElseThrow(()->new RuntimeException("Id not found "+id));
        return true;
     }

     @Transactional
      public UserDto checkAndVerify(Long id, Integer otp) {
        UserEntity doc = doctorRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("User not found"));

        if (Boolean.TRUE.equals(doc.getIsTester()) && Integer.valueOf(0).equals(otp)) {
            doctorRepository.updateOtp(id, null, null);
            return UserMapper.toDto(doc);
        }

        if (doc.getOtp() == null || !doc.getOtp().equals(otp)) {
            throw new RuntimeException("Invalid OTP. Please enter the correct 6-digit code.");
        }

        if (doc.getOtpExpire() == null || LocalDateTime.now().isAfter(doc.getOtpExpire())) {
            throw new RuntimeException("OTP has expired. Please request a new OTP.");
        }

        doctorRepository.updateOtp(id, null, null);
        return UserMapper.toDto(doc);
     }

     @Transactional
     public Integer generateEmailOtp(Long id) {
         UserEntity user = doctorRepository.findById(id).orElse(null);
         if (user != null && Boolean.TRUE.equals(user.getIsTester())) {
             LocalDateTime time = LocalDateTime.now().plusMinutes(60);
             doctorRepository.updateEmailOtp(id, 0, time);
             return 0;
         }
         Integer otp = new Random().nextInt(900000) + 100000;
         LocalDateTime time = LocalDateTime.now().plusMinutes(5);
         doctorRepository.updateEmailOtp(id, otp, time);
         return otp;
     }

     @Transactional
     public boolean verifyEmailOtp(Long id, Integer otp) {
         UserEntity doc = doctorRepository.findById(id)
                 .orElseThrow(() -> new RuntimeException("User not found with ID: " + id));

         if (Boolean.TRUE.equals(doc.getIsTester()) && Integer.valueOf(0).equals(otp)) {
             doctorRepository.updateEmailVerified(id, true);
             return true;
         }

         if (doc.getEmailOtp() == null || !doc.getEmailOtp().equals(otp)) {
             throw new RuntimeException("Invalid OTP");
         }

         if (doc.getEmailOtpExpire() == null || LocalDateTime.now().isAfter(doc.getEmailOtpExpire())) {
             throw new RuntimeException("OTP has expired");
         }

         doctorRepository.updateEmailVerified(id, true);
         return true;
     }
}
