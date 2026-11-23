package resume.miles.userregister.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

@Service
public class EmailService {

    @Autowired
    private JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String senderEmail;

    public void sendOtpEmail(String toEmail, Integer otp) {
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setFrom(new InternetAddress(senderEmail, "Good Mood"));
            helper.setTo(toEmail);
            helper.setSubject(otp + " is your Good Mood email verification code");
            helper.setText(buildEmailHtml(otp), true);

            mailSender.send(mimeMessage);
        } catch (Exception e) {
            throw new RuntimeException("Failed to send verification email: " + e.getMessage(), e);
        }
    }

    private String buildEmailHtml(Integer otp) {
        String template = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>Good Mood Email Verification</title>
                </head>
                <body style="margin: 0; padding: 0; background-color: #f1f5f9; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; color: #1e293b; -webkit-font-smoothing: antialiased;">
                    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color: #f1f5f9; padding: 40px 15px;">
                        <tr>
                            <td align="center">
                                <table role="presentation" width="100%" style="max-width: 540px; background-color: #ffffff; border-radius: 16px; overflow: hidden; box-shadow: 0 10px 25px rgba(0,0,0,0.06); border: 1px solid #e2e8f0;" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td style="background: linear-gradient(135deg, #0B8843 0%, #16A34A 50%, #52B69A 100%); padding: 32px 30px; text-align: center;">
                                            <div style="font-size: 13px; font-weight: 700; letter-spacing: 2.5px; text-transform: uppercase; color: #DCFCE7; margin-bottom: 6px;">
                                                GOOD MOOD SOLUTIONS
                                            </div>
                                            <h1 style="margin: 0; font-size: 24px; font-weight: 800; color: #ffffff; letter-spacing: -0.5px;">
                                                Verify Your Email Address
                                            </h1>
                                            <div style="margin-top: 10px; display: inline-block; background-color: rgba(255, 255, 255, 0.2); padding: 4px 14px; border-radius: 20px; color: #ffffff; font-size: 11px; font-weight: 600; letter-spacing: 0.5px;">
                                                Account Email Verification
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 32px 30px;">
                                            <p style="margin: 0 0 14px 0; font-size: 16px; line-height: 1.5; color: #1e293b; font-weight: 600;">
                                                Hello,
                                            </p>
                                            <p style="margin: 0 0 24px 0; font-size: 14px; line-height: 1.6; color: #475569;">
                                                Thank you for updating your email address on <strong>Good Mood</strong>. Please enter the 6-digit verification code below in the app to confirm your email:
                                            </p>
                                            <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background: #f0fdf4; border: 1.5px solid #bbf7d0; border-radius: 12px; margin-bottom: 24px; text-align: center;">
                                                <tr>
                                                    <td style="padding: 24px 15px;">
                                                        <div style="font-size: 11px; font-weight: 700; letter-spacing: 2px; text-transform: uppercase; color: #166534; margin-bottom: 8px;">
                                                            YOUR VERIFICATION CODE
                                                        </div>
                                                        <div style="font-size: 38px; font-weight: 800; color: #0B8843; letter-spacing: 10px; font-family: 'Courier New', Courier, monospace; line-height: 1.2; margin: 6px 0;">
                                                            {{OTP}}
                                                        </div>
                                                        <div style="font-size: 12px; color: #15803d; font-weight: 600; margin-top: 8px;">
                                                            Valid for 5 minutes only
                                                        </div>
                                                    </td>
                                                </tr>
                                            </table>
                                            <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color: #f8fafc; border-left: 4px solid #52B69A; border-radius: 0 8px 8px 0; margin-bottom: 8px;">
                                                <tr>
                                                    <td style="padding: 14px 16px;">
                                                        <p style="margin: 0; font-size: 12px; line-height: 1.5; color: #475569;">
                                                            <strong style="color: #0f172a;">Security Notice:</strong> Never share this verification code with anyone. Good Mood support will never ask you for your OTP or account credentials. If you did not request this verification, you can safely ignore this email.
                                                        </p>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="background-color: #f8fafc; border-top: 1px solid #f1f5f9; padding: 24px 30px; text-align: center;">
                                            <p style="margin: 0 0 6px 0; font-size: 12px; font-weight: 600; color: #64748b;">
                                                Good Mood Solutions &bull; Mental Health &amp; Wellness Platform
                                            </p>
                                            <p style="margin: 0 0 10px 0; font-size: 11px; color: #94a3b8; line-height: 1.5;">
                                                This is an automated verification email. Replies to this email address are not monitored.
                                            </p>
                                            <p style="margin: 0; font-size: 11px; color: #94a3b8;">
                                                &copy; 2026 Good Mood Solutions. All rights reserved.
                                            </p>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </body>
                </html>
                """;
        return template.replace("{{OTP}}", String.valueOf(otp));
    }
}
