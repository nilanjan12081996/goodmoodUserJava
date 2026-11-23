package resume.miles.superadmin.serviceImpl.login.email;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import resume.miles.superadmin.service.login.email.SuperAdminEmailServiceOtp;

@Service
public class SuperAdminEmailServiceOtpImpl implements SuperAdminEmailServiceOtp {
    @Autowired
    private JavaMailSender mailSender;
    @Autowired
    private TemplateEngine templateEngine;  
    
    @org.springframework.beans.factory.annotation.Value("${spring.mail.username}")
    private String senderEmail;
    
    @org.springframework.beans.factory.annotation.Value("${urls.baseUrl:}")
    private String baseUrl;
    
    @Override
    public void sendOtpEmail(String email, Integer otp) {
        try {
            Context context = new Context();
            context.setVariable("otp", otp);
            context.setVariable("email", email);
            context.setVariable("baseUrl", baseUrl);
            
            String htmlContent = templateEngine.process("superAdminOtpEmal", context);
            
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
        
            helper.setFrom(new InternetAddress(senderEmail, "Good Mood"));
            helper.setTo(email);
            helper.setSubject(otp + " is your Good Mood verification code");
            helper.setText(htmlContent, true);
              
            mailSender.send(mimeMessage); 
        } catch (Exception e) {
            throw new RuntimeException("Failed to send OTP verification email: " + e.getMessage(), e);
        }
    }
}
