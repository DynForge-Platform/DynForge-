package com.dynforge.be.service;

import com.dynforge.be.mapper.UserMapper;
import com.dynforge.be.model.dto.GoogleLoginRequest;
import com.dynforge.be.model.dto.VerifyRegisterOtpRequest;
import com.dynforge.be.model.entity.RegistrationToken;
import com.dynforge.be.model.entity.User;
import com.dynforge.be.model.enums.Role;
import com.dynforge.be.model.enums.UserStatus;
import com.dynforge.be.repository.RefreshTokenRepository;
import com.dynforge.be.repository.RegistrationTokenRepository;
import com.dynforge.be.repository.UniversityRepository;
import com.dynforge.be.repository.UserRepository;
import com.dynforge.be.security.JwtService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthWelcomeEmailTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private RegistrationTokenRepository registrationTokenRepository;
    @Mock
    private UniversityRepository universityRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private UserMapper userMapper;
    @Mock
    private GoogleTokenVerifier googleTokenVerifier;
    @Mock
    private MailService mailService;

    @InjectMocks
    private AuthService authService;

    private static final String TEST_OTP_SECRET = "test-secret-key-for-hmac-sha256-minimum-32-chars";

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(authService, "refreshExpirationMs", 2592000000L);
        ReflectionTestUtils.setField(authService, "otpExpirationMs", 600000L);
        ReflectionTestUtils.setField(authService, "otpSecret", TEST_OTP_SECRET);
    }

    @Test
    @DisplayName("verifyRegisterOtp sends welcome email (mentee) once after OTP activation")
    void verifyRegisterOtp_mentee_sendsWelcomeEmail() {
        String rawOtp = "123456";
        String hashedOtp = ReflectionTestUtils.invokeMethod(authService, "hashOtp", rawOtp);

        RegistrationToken token = RegistrationToken.builder()
                .email("mentee@fpt.edu.vn")
                .fullName("Nguyen Van A")
                .passwordHash("hashed")
                .roles(EnumSet.of(Role.MENTEE))
                .universityId(new ObjectId())
                .otp(hashedOtp)
                .failedAttempts(0)
                .expiresAt(Instant.now().plusSeconds(300))
                .createdAt(Instant.now())
                .build();

        when(registrationTokenRepository.findByEmail("mentee@fpt.edu.vn")).thenReturn(Optional.of(token));
        when(userRepository.existsByEmail("mentee@fpt.edu.vn")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(new ObjectId().toHexString());
            return u;
        });
        when(jwtService.generateToken(any())).thenReturn("access-token");

        authService.verifyRegisterOtp(new VerifyRegisterOtpRequest("mentee@fpt.edu.vn", rawOtp));

        verify(registrationTokenRepository).deleteByEmail("mentee@fpt.edu.vn");
        verify(mailService, times(1)).sendWelcomeEmail("mentee@fpt.edu.vn", "Nguyen Van A", false);
    }

    @Test
    @DisplayName("verifyRegisterOtp sends mentor-specific welcome email when registered as mentor")
    void verifyRegisterOtp_mentorApplicant_sendsMentorWelcomeEmail() {
        String rawOtp = "654321";
        String hashedOtp = ReflectionTestUtils.invokeMethod(authService, "hashOtp", rawOtp);

        RegistrationToken token = RegistrationToken.builder()
                .email("mentor@fpt.edu.vn")
                .fullName("Tran Thi B")
                .passwordHash("hashed")
                .roles(EnumSet.of(Role.MENTEE, Role.MENTOR))
                .universityId(new ObjectId())
                .otp(hashedOtp)
                .failedAttempts(0)
                .expiresAt(Instant.now().plusSeconds(300))
                .createdAt(Instant.now())
                .build();

        when(registrationTokenRepository.findByEmail("mentor@fpt.edu.vn")).thenReturn(Optional.of(token));
        when(userRepository.existsByEmail("mentor@fpt.edu.vn")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(new ObjectId().toHexString());
            return u;
        });
        when(jwtService.generateToken(any())).thenReturn("access-token");

        authService.verifyRegisterOtp(new VerifyRegisterOtpRequest("mentor@fpt.edu.vn", rawOtp));

        verify(mailService, times(1)).sendWelcomeEmail("mentor@fpt.edu.vn", "Tran Thi B", true);
    }

    @Test
    @DisplayName("loginWithGoogle sends welcome email for first-time Google user")
    void loginWithGoogle_firstTimeUser_sendsWelcomeEmail() {
        when(googleTokenVerifier.verify("valid-google-token"))
                .thenReturn(new GoogleTokenVerifier.GoogleUser("newuser@gmail.com", "Google Newbie", "https://img/a.png"));
        when(userRepository.findByEmail("newuser@gmail.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(any())).thenReturn("encoded-random");
        when(universityRepository.findByCode(any())).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(new ObjectId().toHexString());
            return u;
        });
        when(jwtService.generateToken(any())).thenReturn("access-token");

        authService.loginWithGoogle(new GoogleLoginRequest("valid-google-token"));

        verify(userRepository, times(1)).save(any(User.class));
        verify(mailService, times(1)).sendWelcomeEmail("newuser@gmail.com", "Google Newbie", false);
    }

    @Test
    @DisplayName("loginWithGoogle does NOT send welcome email for returning existing Google user")
    void loginWithGoogle_existingUser_doesNotSendWelcomeEmail() {
        User existing = User.builder()
                .id(new ObjectId().toHexString())
                .email("existing@gmail.com")
                .fullName("Existing User")
                .roles(EnumSet.of(Role.MENTEE))
                .avatarUrl("https://img/existing.png")
                .status(UserStatus.ACTIVE)
                .build();

        when(googleTokenVerifier.verify("valid-google-token"))
                .thenReturn(new GoogleTokenVerifier.GoogleUser("existing@gmail.com", "Existing User", "https://img/existing.png"));
        when(userRepository.findByEmail("existing@gmail.com")).thenReturn(Optional.of(existing));
        when(jwtService.generateToken(any())).thenReturn("access-token");

        authService.loginWithGoogle(new GoogleLoginRequest("valid-google-token"));

        verify(mailService, never()).sendWelcomeEmail(any(), any(), anyBoolean());
    }

    @Test
    @DisplayName("MailService.sendWelcomeEmail renders escaped HTML and correct CTA URLs for Mentee and Mentor")
    void mailService_sendWelcomeEmail_rendersHtmlAndSendsWhenConfigured() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Session session = Session.getInstance(new Properties());
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage(session));

        MailService service = new MailService(
                mailSender,
                "smtp-user",
                "no-reply@dynforge.vn",
                "DynForge Support",
                "https://dynforge.tech/"
        );

        service.sendWelcomeEmail("student@fpt.edu.vn", "An <script>&\"'", false);
        service.sendWelcomeEmail("mentor@fpt.edu.vn", "Binh Mentor", true);

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(2)).send(captor.capture());

        MimeMessage menteeMsg = captor.getAllValues().get(0);
        String menteeBody = String.valueOf(menteeMsg.getContent());
        assertEquals("[DynForge] Chào mừng An <script>&\"' đến với DynForge!", menteeMsg.getSubject());
        assertTrue(menteeBody.contains("An &lt;script&gt;&amp;&quot;&#39;"));
        assertFalse(menteeBody.contains("<script>"));
        assertTrue(menteeBody.contains("https://dynforge.tech/mentors"));
        assertTrue(menteeBody.contains("https://dynforge.tech/dashboard"));

        MimeMessage mentorMsg = captor.getAllValues().get(1);
        String mentorBody = String.valueOf(mentorMsg.getContent());
        assertEquals("[DynForge] Chào mừng Binh Mentor đến với DynForge!", mentorMsg.getSubject());
        assertTrue(mentorBody.contains("https://dynforge.tech/mentor/verification"));
    }

    @Test
    @DisplayName("MailService.sendWelcomeEmail skips sending when SMTP username is unconfigured")
    void mailService_sendWelcomeEmail_skipsWhenUnconfigured() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MailService service = new MailService(mailSender, "", "", "DynForge Support", "http://localhost:5173");

        service.sendWelcomeEmail("student@fpt.edu.vn", "Test User", false);

        verify(mailSender, never()).createMimeMessage();
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    @DisplayName("MailService.sendSchoolVerificationOtpEmail renders university context and not password-reset wording")
    void mailService_schoolVerificationOtp_rendersSchoolContextNotPasswordReset() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Session session = Session.getInstance(new Properties());
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage(session));

        MailService service = new MailService(
                mailSender,
                "smtp-user",
                "no-reply@dynforge.vn",
                "DynForge Support",
                "https://dynforge.tech/"
        );

        service.sendSchoolVerificationOtpEmail("sv@fpt.edu.vn", "519083", 10, "Đại học FPT");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(1)).send(captor.capture());

        MimeMessage msg = captor.getValue();
        String body = String.valueOf(msg.getContent());
        assertEquals("[DynForge] Mã xác minh email sinh viên: 519083", msg.getSubject());
        assertTrue(body.contains("519083"));
        assertTrue(body.contains("Đại học FPT"));
        assertFalse(body.toLowerCase().contains("đặt lại mật khẩu"));
    }

    @Test
    @DisplayName("MailService unified templates render accurate pricing and role-specific CTA links")
    void mailService_newBookingAndRejectionAndCancelAndReminders_haveExactTargetLinks() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Session session = Session.getInstance(new Properties());
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage(session));

        MailService service = new MailService(
                mailSender,
                "smtp-user",
                "no-reply@dynforge.vn",
                "DynForge Support",
                "https://dynforge.tech/"
        );

        Instant start = Instant.parse("2026-12-02T12:00:00Z");
        service.sendMentorNewBookingEmail(
                "mentor@fpt.edu.vn", "Le Minh Khoi", "Nguyen Van A", "a@fpt.edu.vn",
                "b123", "room1", "PRN211", "PRN211 - C#", "1-kèm-1", start, 90, 200_000L, 0.15
        );
        service.sendMentorRejectionEmail("applicant@fpt.edu.vn", "Tran Thi B", "PRN211", "Ảnh bị mờ");
        service.sendCancellationNotification("mentee@fpt.edu.vn", "A", "Mentor", "b123", "PRN211", "Hoàn 200.000 ₫", false);
        service.sendCancellationNotification("mentor@fpt.edu.vn", "Khoi", "A", "b123", "PRN211", "Bồi thường 30%", true);
        service.sendRescheduleRequestToMentor("mentor@fpt.edu.vn", "Khoi", "A", "b123", "PRN211", start, start.plusSeconds(86400), 90);
        service.sendMentorMarkTaughtReminder("mentor@fpt.edu.vn", "Khoi", "b123", "PRN211", 12);

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(6)).send(captor.capture());

        String mentorNewBookingBody = String.valueOf(captor.getAllValues().get(0).getContent());
        assertTrue(mentorNewBookingBody.contains("200.000"));
        assertTrue(mentorNewBookingBody.contains("170.000"));
        assertTrue(mentorNewBookingBody.contains("https://dynforge.tech/mentor/sessions?tab=Requests"));
        assertFalse(mentorNewBookingBody.contains("?join=b123"));

        String rejectionBody = String.valueOf(captor.getAllValues().get(1).getContent());
        assertTrue(rejectionBody.contains("https://dynforge.tech/become-a-mentor/apply"));

        String menteeCancelBody = String.valueOf(captor.getAllValues().get(2).getContent());
        assertTrue(menteeCancelBody.contains("https://dynforge.tech/dashboard/wallet"));

        String mentorCancelBody = String.valueOf(captor.getAllValues().get(3).getContent());
        assertTrue(mentorCancelBody.contains("https://dynforge.tech/mentor/earnings"));

        String rescheduleReqBody = String.valueOf(captor.getAllValues().get(4).getContent());
        assertTrue(rescheduleReqBody.contains("https://dynforge.tech/mentor/sessions?tab=Reschedule"));

        String reminderBody = String.valueOf(captor.getAllValues().get(5).getContent());
        assertTrue(reminderBody.contains("https://dynforge.tech/mentor/sessions?tab=Accepted"));
        assertFalse(reminderBody.contains("tech//mentor"));
    }
}
