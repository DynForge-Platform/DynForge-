package com.dynforge.be.service;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Sends transactional emails via SMTP (Brevo / Gmail App Password) using the
 * unified 620px DynForge dark-navy email layout with semantic accent tokens.
 * When spring.mail.username is left blank, falls back to logging only.
 */
@Slf4j
@Service
public class MailService {

    private static final String DEFAULT_PORTAL_SUBTITLE = "Peer-to-Peer Academic Mentorship Platform";
    private static final String MENTOR_PORTAL_SUBTITLE = "Cổng Quản Lý Giảng Viên & Cố Vấn Học Thuật";
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Locale VI_LOCALE = Locale.forLanguageTag("vi-VN");

    private enum EmailAccent {
        CYAN(
                "#06b6d4", "#38bdf8", "#67e8f9", "#083344", "#0284c7",
                "linear-gradient(135deg, #06b6d4 0%, #2563eb 100%)", "#ffffff", "#081b38"
        ),
        EMERALD(
                "#10b981", "#34d399", "#6ee7b7", "#064e3b", "#059669",
                "linear-gradient(135deg, #10b981 0%, #059669 100%)", "#ffffff", "#062620"
        ),
        AMBER(
                "#f59e0b", "#fbbf24", "#fde68a", "#451a03", "#d97706",
                "linear-gradient(135deg, #f59e0b 0%, #d97706 100%)", "#020b18", "#271707"
        ),
        ROSE(
                "#ef4444", "#f87171", "#fecaca", "#450a0a", "#dc2626",
                "linear-gradient(135deg, #ef4444 0%, #dc2626 100%)", "#ffffff", "#280b10"
        );

        final String hex;
        final String soft;
        final String light;
        final String badgeBg;
        final String badgeBorder;
        final String btnGradient;
        final String btnText;
        final String tintBg;

        EmailAccent(String hex, String soft, String light, String badgeBg, String badgeBorder,
                    String btnGradient, String btnText, String tintBg) {
            this.hex = hex;
            this.soft = soft;
            this.light = light;
            this.badgeBg = badgeBg;
            this.badgeBorder = badgeBorder;
            this.btnGradient = btnGradient;
            this.btnText = btnText;
            this.tintBg = tintBg;
        }
    }

    private final JavaMailSender mailSender;
    private final String username;
    private final String fromEmail;
    private final String senderName;
    private final String frontendBaseUrl;

    public MailService(JavaMailSender mailSender,
                       @Value("${spring.mail.username:}") String username,
                       @Value("${app.mail.from:}") String fromEmail,
                       @Value("${app.mail.sender-name:DynForge Support}") String senderName,
                       @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl) {
        this.mailSender = mailSender;
        this.username = username;
        this.fromEmail = fromEmail;
        this.senderName = senderName;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    public boolean isConfigured() {
        return username != null && !username.isBlank();
    }

    private String frontendUrl(String path) {
        String base = (frontendBaseUrl != null && !frontendBaseUrl.isBlank())
                ? frontendBaseUrl.trim()
                : "http://localhost:5173";
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (path == null || path.isBlank()) {
            return base;
        }
        String cleanPath = path.startsWith("/") ? path : "/" + path;
        return base + cleanPath;
    }

    /**
     * Link that opens the meeting room inside the DynForge web app (not meet.jit.si directly),
     * so the session can be recorded and the recording reaches the admin recordings page.
     */
    private String joinRoomUrl(String dashboardPath, String bookingId) {
        return frontendUrl(dashboardPath) + "?join=" + bookingId;
    }

    private String formatVnd(long amount) {
        return NumberFormat.getInstance(VI_LOCALE).format(amount) + " ₫";
    }

    private String escapeHtml(String input) {
        if (input == null) return "";
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private String detailRow(String label, String valueHtml, boolean isLast) {
        String border = isLast ? "" : "border-bottom:1px solid #1e293b;";
        return "<tr>"
                + "<td style=\"padding:9px 8px 9px 0;color:#94a3b8;font-size:13px;width:40%;vertical-align:top;" + border + "\">"
                + escapeHtml(label)
                + "</td>"
                + "<td style=\"padding:9px 0;color:#ffffff;font-size:13px;font-weight:600;vertical-align:top;" + border + "\">"
                + valueHtml
                + "</td>"
                + "</tr>";
    }

    private String otpSpotlightBlock(String label, String otp, String validityText, String footerHintHtml) {
        return """
                <div style="background-color:#081b38;background-image:linear-gradient(180deg,#081b38 0%,#081b38 100%);border:1.5px solid #06b6d4;border-radius:16px;padding:24px 18px;text-align:center;margin-bottom:18px;">
                  <div style="font-size:12px;font-weight:700;color:#67e8f9;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:12px;">{{OTP_LABEL}}</div>
                  <div style="display:inline-block;background-color:#020b18;border:1px solid #0284c7;border-radius:12px;padding:14px 26px;font-size:32px;font-weight:900;letter-spacing:10px;color:#38bdf8;font-family:'Courier New',monospace;">{{OTP_CODE}}</div>
                  <p style="margin:14px 0 0;font-size:13px;color:#cbd5e1;">{{VALIDITY_TEXT}}</p>
                </div>
                <div style="background-color:#0b152d;border:1px solid #1e293b;border-radius:12px;padding:14px 16px;font-size:12px;color:#94a3b8;line-height:1.6;">
                  {{HINT_HTML}}
                </div>
                """
                .replace("{{OTP_LABEL}}", escapeHtml(label))
                .replace("{{OTP_CODE}}", escapeHtml(otp))
                .replace("{{VALIDITY_TEXT}}", validityText)
                .replace("{{HINT_HTML}}", footerHintHtml);
    }

    private String buildUnifiedEmailLayout(
            EmailAccent accent,
            String portalSubtitle,
            String preheader,
            String badgeText,
            String title,
            String introHtml,
            String bodyHtml,
            String ctaText,
            String ctaUrl,
            String secondaryText,
            String secondaryUrl
    ) {
        String subtitle = (portalSubtitle != null && !portalSubtitle.isBlank())
                ? portalSubtitle
                : DEFAULT_PORTAL_SUBTITLE;

        String ctaBlock = "";
        if (ctaText != null && !ctaText.isBlank() && ctaUrl != null && !ctaUrl.isBlank()) {
            String secondaryBlock = "";
            if (secondaryText != null && !secondaryText.isBlank() && secondaryUrl != null && !secondaryUrl.isBlank()) {
                secondaryBlock = "<div style=\"margin-top:14px;\"><a href=\"" + escapeHtml(secondaryUrl)
                        + "\" target=\"_blank\" style=\"color:" + accent.soft
                        + ";font-size:13px;font-weight:600;text-decoration:underline;\">"
                        + escapeHtml(secondaryText) + "</a></div>";
            }
            ctaBlock = "<div style=\"text-align:center;margin:28px 0 8px;\">"
                    + "<a href=\"" + escapeHtml(ctaUrl)
                    + "\" target=\"_blank\" style=\"display:inline-block;background:" + accent.btnGradient
                    + ";color:" + accent.btnText
                    + ";font-size:15px;font-weight:800;text-decoration:none;padding:14px 30px;border-radius:12px;letter-spacing:0.3px;\">"
                    + escapeHtml(ctaText)
                    + "</a>"
                    + secondaryBlock
                    + "</div>";
        }

        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <meta name="color-scheme" content="light only" />
                  <meta name="supported-color-schemes" content="light only" />
                  <title>{{TITLE}}</title>
                  <style>
                    :root { color-scheme: light only; supported-color-schemes: light only; }
                    body, table, td, div, p, span, h1, h2 { -webkit-font-smoothing: antialiased; }
                  </style>
                </head>
                <body style="margin:0;padding:0;background-color:#020b18;background-image:linear-gradient(180deg,#020b18 0%,#020b18 100%);color:#f8fafc;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;width:100% !important;">
                  <div style="display:none;max-height:0;overflow:hidden;opacity:0;mso-hide:all;">{{PREHEADER}}</div>
                  <table width="100%" border="0" cellpadding="0" cellspacing="0" bgcolor="#020b18" style="width:100%;margin:0;padding:0;background-color:#020b18;background-image:linear-gradient(180deg,#020b18 0%,#020b18 100%);border-collapse:collapse;">
                    <tr>
                      <td align="center" bgcolor="#020b18" style="padding:0;margin:0;background-color:#020b18;background-image:linear-gradient(180deg,#020b18 0%,#020b18 100%);">
                        <!-- Unified Brand Header -->
                        <div style="width:100%;background-color:#07152d;background-image:linear-gradient(180deg,#07152d 0%,#020b18 100%);border-bottom:2px solid {{ACCENT_HEX}};padding:26px 20px 22px;text-align:center;box-sizing:border-box;">
                          <div style="color:#ffffff;font-size:24px;font-weight:900;letter-spacing:1.2px;text-transform:uppercase;margin:0 0 4px;">
                            DYN<span style="color:{{ACCENT_HEX}};">FORGE</span>
                          </div>
                          <div style="color:{{ACCENT_LIGHT}};font-size:11px;font-weight:700;letter-spacing:1.8px;text-transform:uppercase;">
                            {{SUBTITLE}}
                          </div>
                        </div>

                        <!-- Centered 620px Body Container -->
                        <div style="width:100%;max-width:620px;margin:0 auto;padding:28px 18px 32px;text-align:left;box-sizing:border-box;background-color:#020b18;background-image:linear-gradient(180deg,#020b18 0%,#020b18 100%);">
                          <div style="text-align:center;margin-bottom:24px;">
                            <span style="display:inline-block;background-color:{{BADGE_BG}};background-image:linear-gradient(180deg,{{BADGE_BG}} 0%,{{BADGE_BG}} 100%);color:{{ACCENT_LIGHT}};border:1px solid {{BADGE_BORDER}};border-radius:999px;padding:6px 16px;font-size:12px;font-weight:700;letter-spacing:0.4px;margin-bottom:14px;">
                              {{BADGE_TEXT}}
                            </span>
                            <h1 style="color:#ffffff;margin:0 0 8px;font-size:22px;font-weight:800;line-height:1.3;">
                              {{TITLE}}
                            </h1>
                            <p style="color:#94a3b8;margin:0 auto;font-size:14px;line-height:1.6;max-width:520px;">
                              {{INTRO_HTML}}
                            </p>
                          </div>

                          {{BODY_HTML}}
                          {{CTA_BLOCK}}
                        </div>

                        <!-- Unified Footer -->
                        <div style="width:100%;background-color:#010712;background-image:linear-gradient(180deg,#010712 0%,#010712 100%);border-top:1px solid #1e293b;padding:24px 18px;text-align:center;box-sizing:border-box;">
                          <p style="margin:0 0 5px;font-size:13px;font-weight:700;color:#94a3b8;">
                            DynForge Platform — Build People. Forge Futures.
                          </p>
                          <p style="margin:0 0 6px;font-size:12px;color:#64748b;line-height:1.5;">
                            Email tự động gửi từ hệ thống DynForge. Vui lòng không trả lời trực tiếp thư này.
                          </p>
                          <p style="margin:0;font-size:12px;color:#475569;">
                            © 2026 DynForge. Mọi quyền được bảo lưu.
                          </p>
                        </div>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """
                .replace("{{TITLE}}", escapeHtml(title))
                .replace("{{PREHEADER}}", escapeHtml(preheader != null ? preheader : ""))
                .replace("{{ACCENT_HEX}}", accent.hex)
                .replace("{{ACCENT_LIGHT}}", accent.light)
                .replace("{{SUBTITLE}}", escapeHtml(subtitle))
                .replace("{{BADGE_BG}}", accent.badgeBg)
                .replace("{{BADGE_BORDER}}", accent.badgeBorder)
                .replace("{{BADGE_TEXT}}", escapeHtml(badgeText))
                .replace("{{INTRO_HTML}}", introHtml)
                .replace("{{BODY_HTML}}", bodyHtml)
                .replace("{{CTA_BLOCK}}", ctaBlock);
    }

    private String formatVnDate(Instant startAt) {
        ZonedDateTime startVn = startAt.atZone(VN_ZONE);
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("EEEE, 'ngày' dd/MM/yyyy", VI_LOCALE);
        String rawDate = startVn.format(dateFormatter);
        if (rawDate != null && !rawDate.isEmpty()) {
            return Character.toUpperCase(rawDate.charAt(0)) + rawDate.substring(1);
        }
        return rawDate != null ? rawDate : "";
    }

    private String formatVnTimeRange(Instant startAt, int durationMin) {
        ZonedDateTime startVn = startAt.atZone(VN_ZONE);
        ZonedDateTime endVn = startAt.plus(Duration.ofMinutes(durationMin)).atZone(VN_ZONE);
        DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm", VI_LOCALE);
        return startVn.format(timeFormatter) + " - " + endVn.format(timeFormatter);
    }

    private String formatVnDateTimeRange(Instant startAt, int durationMin) {
        return formatVnDate(startAt) + " | " + formatVnTimeRange(startAt, durationMin) + " (GMT+7)";
    }

    // ── 1. OTP Emails (Password Reset, Registration, School Email Verification) ──

    /** Sends the password-reset OTP asynchronously. */
    @Async
    public void sendOtpEmail(String to, String otp, long validMinutes) {
        if (to == null || to.isBlank()) return;
        if (!isConfigured()) {
            log.info("[OTP] Password reset code for {} is: {} (mail not configured — logged only)", to, otp);
            return;
        }
        String body = otpSpotlightBlock(
                "MÃ OTP ĐẶT LẠI MẬT KHẨU",
                otp,
                "Mã có hiệu lực trong <strong style=\"color:#ffffff;\">" + validMinutes + " phút</strong>.",
                "🛡️ Nếu bạn không thực hiện yêu cầu đặt lại mật khẩu, hãy bỏ qua email này — mật khẩu hiện tại của bạn vẫn an toàn."
        );
        String html = buildUnifiedEmailLayout(
                EmailAccent.CYAN,
                DEFAULT_PORTAL_SUBTITLE,
                "Sử dụng mã " + otp + " trong vòng " + validMinutes + " phút để đặt lại mật khẩu DynForge.",
                "🔑 KHÔI PHỤC MẬT KHẨU",
                "Yêu Cầu Đặt Lại Mật Khẩu",
                "Hệ thống vừa nhận được yêu cầu đặt lại mật khẩu cho tài khoản <strong style=\"color:#ffffff;\">DynForge</strong> của bạn. Nhập mã xác thực bên dưới để tiếp tục.",
                body,
                null, null, null, null
        );
        sendEmailDirect(to, "[DynForge] Mã OTP đặt lại mật khẩu: " + otp, html);
    }

    /** Sends the registration OTP asynchronously to verify that the user's email actually exists. */
    @Async
    public void sendRegistrationOtpEmail(String to, String otp, long validMinutes) {
        if (to == null || to.isBlank()) return;
        if (!isConfigured()) {
            log.info("[OTP] Registration verification code for {} is: {} (mail not configured — logged only)", to, otp);
            return;
        }
        String body = otpSpotlightBlock(
                "MÃ XÁC THỰC CỦA BẠN",
                otp,
                "Mã có hiệu lực trong <strong style=\"color:#ffffff;\">" + validMinutes + " phút</strong>.",
                "🛡️ <strong style=\"color:#e2e8f0;\">Lưu ý bảo mật:</strong> Tuyệt đối không chia sẻ mã OTP này cho bất kỳ ai. DynForge không bao giờ yêu cầu mã OTP qua tin nhắn hay điện thoại."
        );
        String html = buildUnifiedEmailLayout(
                EmailAccent.CYAN,
                DEFAULT_PORTAL_SUBTITLE,
                "Nhập mã " + otp + " trong vòng " + validMinutes + " phút để kích hoạt tài khoản DynForge của bạn.",
                "🔐 XÁC THỰC ĐĂNG KÝ TÀI KHOẢN",
                "Mã OTP Kích Hoạt Tài Khoản",
                "Xin chào, cảm ơn bạn đã đăng ký tham gia <strong style=\"color:#ffffff;\">DynForge</strong>. Hãy nhập mã xác thực 6 chữ số bên dưới để hoàn tất tạo tài khoản.",
                body,
                null, null, null, null
        );
        sendEmailDirect(to, "[DynForge] Mã xác thực tạo tài khoản: " + otp, html);
    }

    /** Sends the university email verification OTP asynchronously (separate from password-reset OTP). */
    @Async
    public void sendSchoolVerificationOtpEmail(String to, String otp, long validMinutes, String universityName) {
        if (to == null || to.isBlank()) return;
        if (!isConfigured()) {
            log.info("[OTP] School verification code for {} ({}) is: {} (mail not configured — logged only)",
                    to, universityName, otp);
            return;
        }
        String uniSegment = (universityName != null && !universityName.isBlank())
                ? " thuộc <strong style=\"color:#ffffff;\">" + escapeHtml(universityName.trim()) + "</strong>"
                : "";
        String introHtml = "Bạn đang liên kết email trường <strong style=\"color:#38bdf8;\">"
                + escapeHtml(to.trim()) + "</strong> với tài khoản DynForge" + uniSegment + ".";

        String body = otpSpotlightBlock(
                "MÃ XÁC MINH EMAIL TRƯỜNG",
                otp,
                "Mã có hiệu lực trong <strong style=\"color:#ffffff;\">" + validMinutes + " phút</strong> (tối đa 5 lần nhập sai).",
                "✓ Sau khi xác minh, hồ sơ của bạn sẽ hiển thị huy hiệu sinh viên đã xác thực và rút ngắn quy trình xét duyệt Mentor."
        );
        String html = buildUnifiedEmailLayout(
                EmailAccent.CYAN,
                DEFAULT_PORTAL_SUBTITLE,
                "Nhập mã " + otp + " để xác minh email trường đại học trên DynForge.",
                "🎓 XÁC MINH EMAIL TRƯỜNG ĐẠI HỌC",
                "Xác Thực Email Sinh Viên",
                introHtml,
                body,
                null, null, null, null
        );
        sendEmailDirect(to, "[DynForge] Mã xác minh email sinh viên: " + otp, html);
    }

    // ── 2. Welcome Email (OTP Activation & First-Time Google Sign-In) ──────────

    /**
     * Sends an automated welcome email asynchronously after a new user account is activated
     * (via email OTP registration or first-time Google Sign-In).
     */
    @Async
    public void sendWelcomeEmail(String toEmail, String fullName, boolean registeredAsMentor) {
        if (toEmail == null || toEmail.isBlank()) return;

        if (!isConfigured()) {
            log.info("[Welcome Email] (Mail not configured) Welcome email for {} (mentorApplicant={})",
                    toEmail, registeredAsMentor);
            return;
        }

        String trimmedName = (fullName != null && !fullName.isBlank()) ? fullName.trim() : null;
        String greeting = trimmedName != null ? escapeHtml(trimmedName) : "Bạn";

        String subject = trimmedName != null
                ? "[DynForge] Chào mừng " + trimmedName + " đến với DynForge!"
                : "[DynForge] Chào mừng bạn đến với nền tảng học thuật DynForge!";

        String html;
        if (registeredAsMentor) {
            String body = """
                    <div style="background-color:#062620;background-image:linear-gradient(180deg,#062620 0%,#062620 100%);border:1px solid #10b981;border-radius:16px;padding:20px 22px;margin-bottom:8px;">
                      <div style="font-size:12px;font-weight:800;color:#6ee7b7;text-transform:uppercase;letter-spacing:1.2px;margin-bottom:12px;">LỘ TRÌNH MỞ KHÓA CỔNG MENTOR</div>
                      <ol style="margin:0;padding-left:18px;color:#d1fae5;font-size:13px;line-height:1.8;">
                        <li>Cập nhật chuyên ngành, tiểu sử và danh sách các môn học bạn muốn hướng dẫn.</li>
                        <li>Tải lên minh chứng học thuật (bảng điểm / thẻ sinh viên) tại trang Xác minh.</li>
                        <li>Sau khi Ban Quản Trị phê duyệt, hệ thống tự động mở khóa Lịch rảnh và Thu nhập.</li>
                      </ol>
                    </div>
                    """;
            html = buildUnifiedEmailLayout(
                    EmailAccent.EMERALD,
                    MENTOR_PORTAL_SUBTITLE,
                    "Hoàn tất hồ sơ minh chứng chuyên môn để mở khóa Bảng điều khiển Mentor.",
                    "🎓 TÀI KHOẢN MENTOR ĐÃ KÍCH HOẠT",
                    "Chào Mừng Gia Nhập Đội Ngũ Mentor!",
                    "Xin chào <strong style=\"color:#ffffff;\">" + greeting + "</strong>, tài khoản của bạn trên nền tảng DynForge đã sẵn sàng. Hãy hoàn tất bước xác minh học thuật để mở khóa toàn bộ Bảng điều khiển giảng dạy.",
                    body,
                    "📋 Hoàn Tất Hồ Sơ Xác Minh Mentor",
                    frontendUrl("/mentor/verification"),
                    null, null
            );
        } else {
            String body = """
                    <div style="background-color:#081b38;background-image:linear-gradient(180deg,#081b38 0%,#081b38 100%);border:1px solid #06b6d4;border-radius:16px;padding:20px 22px;margin-bottom:8px;">
                      <div style="font-size:12px;font-weight:800;color:#67e8f9;text-transform:uppercase;letter-spacing:1.2px;margin-bottom:14px;">3 BƯỚC BẮT ĐẦU NHANH</div>
                      <table width="100%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;">
                        <tr>
                          <td style="padding:8px 10px 8px 0;vertical-align:top;width:28px;font-size:16px;">🔍</td>
                          <td style="padding:8px 0;border-bottom:1px solid #1e293b;font-size:13px;line-height:1.5;color:#cbd5e1;">
                            <strong style="color:#ffffff;">Tìm đúng Mentor theo trường &amp; môn học:</strong> Lọc theo mã môn, đánh giá và khung giờ rảnh thực tế.
                          </td>
                        </tr>
                        <tr>
                          <td style="padding:8px 10px 8px 0;vertical-align:top;width:28px;font-size:16px;">🛡️</td>
                          <td style="padding:8px 0;border-bottom:1px solid #1e293b;font-size:13px;line-height:1.5;color:#cbd5e1;">
                            <strong style="color:#ffffff;">Đặt lịch bảo vệ bằng Ký quỹ Escrow:</strong> Học phí chỉ giải ngân cho Mentor khi buổi học diễn ra trọn vẹn.
                          </td>
                        </tr>
                        <tr>
                          <td style="padding:8px 10px 8px 0;vertical-align:top;width:28px;font-size:16px;">💳</td>
                          <td style="padding:8px 0;font-size:13px;line-height:1.5;color:#cbd5e1;">
                            <strong style="color:#ffffff;">Nạp ví PayOS VietQR 24/7:</strong> Tự động cập nhật số dư và quản lý toàn bộ buổi học trên Dashboard.
                          </td>
                        </tr>
                      </table>
                    </div>
                    """;
            html = buildUnifiedEmailLayout(
                    EmailAccent.CYAN,
                    DEFAULT_PORTAL_SUBTITLE,
                    "Tài khoản đã sẵn sàng — khám phá Mentor đã xác minh và đặt lịch bảo vệ Escrow.",
                    "✨ CHÀO MỪNG THÀNH VIÊN MỚI",
                    "Chào Mừng Bạn Đến Với DynForge!",
                    "Xin chào <strong style=\"color:#ffffff;\">" + greeting + "</strong>, cảm ơn bạn đã đăng ký tài khoản tại <strong style=\"color:#ffffff;\">DynForge</strong> — nền tảng kết nối mentor học thuật theo trường đại học.",
                    body,
                    "🚀 Khám Phá Mentor Ngay",
                    frontendUrl("/mentors"),
                    "Truy cập Bảng điều khiển học viên →",
                    frontendUrl("/dashboard")
            );
        }

        sendEmailDirect(toEmail, subject, html);
    }

    // ── 3. Booking Confirmation & Mentor New Booking Emails ────────────────────

    @Async
    public void sendBookingPaymentSuccessEmail(
            String menteeEmail,
            String menteeName,
            String bookingId,
            String roomId,
            String courseCode,
            String courseName,
            String mentorName,
            String formatStr,
            Instant startAt,
            int durationMin,
            long price
    ) {
        if (menteeEmail == null || menteeEmail.isBlank()) {
            log.warn("Cannot send booking confirmation: mentee email is empty for booking #{}", bookingId);
            return;
        }

        String dateStr = formatVnDate(startAt);
        String timeRangeStr = formatVnTimeRange(startAt, durationMin);
        String formattedPrice = formatVnd(price);
        String greetingName = (menteeName != null && !menteeName.isBlank()) ? escapeHtml(menteeName.trim()) : "Bạn";
        String safeCourse = escapeHtml(courseName != null && !courseName.isBlank() ? courseName : courseCode);
        String safeMentor = escapeHtml(mentorName != null && !mentorName.isBlank() ? mentorName : "Mentor");
        String safeFormat = escapeHtml(formatStr != null ? formatStr : "Trực tuyến");

        if (!isConfigured()) {
            log.info("[Booking Payment Email] (Mail not configured) Booking #{} confirmed for {}: Date={}, Time={}, Course={}, Mentor={}, Price={}",
                    bookingId, menteeEmail, dateStr, timeRangeStr, courseName, mentorName, formattedPrice);
            return;
        }

        String body = """
                <div style="background-color:#081b38;background-image:linear-gradient(180deg,#081b38 0%,#081b38 100%);border:1.5px solid #06b6d4;border-radius:16px;padding:18px 20px;margin-bottom:16px;">
                  <div style="font-size:11px;font-weight:800;color:#67e8f9;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:10px;">⏰ THỜI GIAN HỌC (GIỜ VIỆT NAM · GMT+7)</div>
                  <div style="font-size:17px;font-weight:800;color:#ffffff;margin-bottom:8px;">{{DATE_STR}}</div>
                  <span style="display:inline-block;background-color:#083344;border:1px solid #0284c7;color:#38bdf8;font-size:15px;font-weight:800;padding:6px 14px;border-radius:8px;">{{TIME_RANGE}} · {{DURATION}} phút</span>
                </div>

                <div style="background-color:#0b152d;border:1px solid #1e293b;border-radius:16px;padding:16px 20px;margin-bottom:16px;">
                  <div style="font-size:11px;font-weight:800;color:#64748b;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:8px;">📋 CHI TIẾT BUỔI HỌC</div>
                  <table width="100%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;">
                    {{ROWS}}
                  </table>
                </div>

                <div style="background-color:#07172e;border:1px solid #1e3a8a;border-radius:14px;padding:16px 18px;font-size:12px;line-height:1.65;color:#cbd5e1;">
                  <div style="color:#38bdf8;font-weight:800;text-transform:uppercase;letter-spacing:0.6px;margin-bottom:8px;">🛡️ TÓM TẮT QUYỀN LỢI KÝ QUỸ ESCROW</div>
                  <div style="margin-bottom:6px;"><strong style="color:#34d399;">✓ Hoàn 100%:</strong> Mentor hủy / vắng mặt (No-show), hoặc bạn hủy khi Mentor chưa nhận lớp / trước giờ học ≥ 24 giờ.</div>
                  <div style="margin-bottom:6px;"><strong style="color:#fbbf24;">◐ Hoàn 70%:</strong> Hủy trong khung 12h – 24h trước giờ học (30% bồi thường thời gian chuẩn bị của Mentor).</div>
                  <div><strong style="color:#f87171;">✕ Dưới 12 giờ:</strong> Khóa hủy trực tiếp; bạn được đổi lịch miễn phí tối đa 2 lần hoặc mở Khiếu nại (Dispute) nếu buổi học có sự cố.</div>
                </div>
                """
                .replace("{{DATE_STR}}", escapeHtml(dateStr))
                .replace("{{TIME_RANGE}}", escapeHtml(timeRangeStr))
                .replace("{{DURATION}}", String.valueOf(durationMin))
                .replace("{{ROWS}}",
                        detailRow("Môn học", safeCourse, false)
                                + detailRow("Mentor phụ trách", safeMentor, false)
                                + detailRow("Hình thức", safeFormat, false)
                                + detailRow("Học phí ký quỹ", "<span style=\"color:#34d399;font-size:15px;font-weight:800;\">" + escapeHtml(formattedPrice) + "</span> <span style=\"color:#94a3b8;font-size:12px;font-weight:400;\">(Đang giữ Escrow)</span>", false)
                                + detailRow("Mã lịch hẹn", "<span style=\"color:#38bdf8;font-family:monospace;\">#" + escapeHtml(bookingId) + "</span>", true)
                );

        String html = buildUnifiedEmailLayout(
                EmailAccent.CYAN,
                DEFAULT_PORTAL_SUBTITLE,
                dateStr + " · " + timeRangeStr + " (GMT+7) · " + formattedPrice + " đã được bảo vệ trong Escrow.",
                "✓ ĐẶT LỊCH & KÝ QUỸ THÀNH CÔNG",
                "Xác Nhận Lịch Học Của Bạn",
                "Xin chào <strong style=\"color:#ffffff;\">" + greetingName + "</strong>, lịch học của bạn đã được tạo thành công. Học phí <strong style=\"color:#34d399;\">" + escapeHtml(formattedPrice) + "</strong> đang được giữ an toàn trong Quỹ Ký Quỹ DynForge Escrow.",
                body,
                "🚀 Vào Phòng Học Trực Tuyến",
                joinRoomUrl("/dashboard/sessions", bookingId),
                "Xem lịch học trên Bảng điều khiển sinh viên →",
                frontendUrl("/dashboard/sessions")
        );

        sendEmailDirect(menteeEmail, "[DynForge] Xác nhận đặt lịch & thanh toán thành công - Môn " + courseCode, html);
    }

    @Async
    public void sendBookingPaymentSuccessEmail(
            String menteeEmail,
            String menteeName,
            String bookingId,
            String courseCode,
            String courseName,
            String mentorName,
            String formatStr,
            Instant startAt,
            int durationMin,
            long price
    ) {
        sendBookingPaymentSuccessEmail(menteeEmail, menteeName, bookingId, null, courseCode, courseName, mentorName, formatStr, startAt, durationMin, price);
    }

    /**
     * Gửi email thông báo cho Mentor khi có Mentee đặt lịch học và thanh toán ký quỹ thành công.
     * Hiển thị minh bạch cả tổng học phí ký quỹ lẫn thù lao thực nhận sau phí nền tảng,
     * và điều hướng tới tab Yêu cầu (/mentor/sessions?tab=Requests) để Mentor bấm Chấp nhận.
     */
    @Async
    public void sendMentorNewBookingEmail(
            String mentorEmail,
            String mentorName,
            String menteeName,
            String menteeEmail,
            String bookingId,
            String roomId,
            String courseCode,
            String courseName,
            String formatStr,
            Instant startAt,
            int durationMin,
            long grossPrice,
            Double commissionRate
    ) {
        if (mentorEmail == null || mentorEmail.isBlank()) {
            log.warn("Cannot send mentor booking notification: mentor email is empty for booking #{}", bookingId);
            return;
        }

        double effectiveRate = (commissionRate != null && commissionRate > 0.0 && commissionRate < 1.0)
                ? commissionRate
                : 0.15;
        long netEarnings = Math.round(grossPrice * (1.0 - effectiveRate));
        int mentorSharePct = (int) Math.round((1.0 - effectiveRate) * 100.0);
        int feePct = 100 - mentorSharePct;

        String dateStr = formatVnDate(startAt);
        String timeRangeStr = formatVnTimeRange(startAt, durationMin);
        String formattedGross = formatVnd(grossPrice);
        String formattedNet = formatVnd(netEarnings);

        String greetingMentor = (mentorName != null && !mentorName.isBlank()) ? mentorName.trim() : "Giảng viên";
        String studentName = (menteeName != null && !menteeName.isBlank()) ? menteeName.trim() : "Học viên";
        String studentMailDisplay = (menteeEmail != null && !menteeEmail.isBlank()) ? menteeEmail.trim() : "Đã bảo mật qua hệ thống";
        String safeCourse = escapeHtml(courseName != null && !courseName.isBlank() ? courseName : courseCode);
        String safeFormat = escapeHtml(formatStr != null ? formatStr : "Trực tuyến");

        if (!isConfigured()) {
            log.info("[Mentor Booking Email] (Mail not configured) Booking #{} notification for mentor {}: Mentee={}, Date={}, Time={}, Course={}, Gross={}, Net={}",
                    bookingId, mentorEmail, studentName, dateStr, timeRangeStr, courseName, formattedGross, formattedNet);
            return;
        }

        String body = """
                <div style="background-color:#062620;background-image:linear-gradient(180deg,#062620 0%,#062620 100%);border:1.5px solid #10b981;border-radius:16px;padding:18px 20px;margin-bottom:16px;">
                  <div style="font-size:11px;font-weight:800;color:#6ee7b7;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:10px;">⏰ KHUNG GIỜ DẠY (GIỜ VIỆT NAM · GMT+7)</div>
                  <div style="font-size:17px;font-weight:800;color:#ffffff;margin-bottom:8px;">{{DATE_STR}}</div>
                  <span style="display:inline-block;background-color:#064e3b;border:1px solid #059669;color:#6ee7b7;font-size:15px;font-weight:800;padding:6px 14px;border-radius:8px;">{{TIME_RANGE}} · {{DURATION}} phút</span>
                </div>

                <div style="background-color:#0b152d;border:1px solid #1e293b;border-radius:16px;padding:16px 20px;margin-bottom:16px;">
                  <div style="font-size:11px;font-weight:800;color:#64748b;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:8px;">📋 THÔNG TIN HỌC VIÊN &amp; THÙ LAO KÝ QUỸ</div>
                  <table width="100%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;">
                    {{ROWS}}
                  </table>
                </div>

                <div style="background-color:#041a18;border-left:3px solid #10b981;border-radius:10px;padding:14px 16px;font-size:12px;color:#d1fae5;line-height:1.65;">
                  <div style="color:#6ee7b7;font-weight:800;margin-bottom:6px;">💼 LƯU Ý NHẬN LỚP &amp; GIẢI NGÂN ESCROW</div>
                  <div style="margin-bottom:5px;">• Vui lòng bấm <strong>"Chấp nhận"</strong> tại tab <strong>Yêu cầu</strong> để xác nhận lịch dạy với học viên.</div>
                  <div style="margin-bottom:5px;">• Sau khi dạy xong, nhớ bấm <strong>"Đã dạy xong (Mark Taught)"</strong> trong vòng 24 giờ — tiền sẽ giải ngân khi học viên xác nhận hoặc tự động sau 24 giờ.</div>
                  <div>• Học viên hủy trong khung 12h – 24h trước giờ học: bạn nhận bồi thường 30% (sau phí nền tảng). Mentor tự hủy hoặc vắng mặt (No-show): hoàn 100% cho học viên.</div>
                </div>
                """
                .replace("{{DATE_STR}}", escapeHtml(dateStr))
                .replace("{{TIME_RANGE}}", escapeHtml(timeRangeStr))
                .replace("{{DURATION}}", String.valueOf(durationMin))
                .replace("{{ROWS}}",
                        detailRow("Học viên", escapeHtml(studentName) + " <span style=\"color:#38bdf8;font-weight:400;\">(" + escapeHtml(studentMailDisplay) + ")</span>", false)
                                + detailRow("Môn học", safeCourse, false)
                                + detailRow("Hình thức", safeFormat, false)
                                + detailRow("Học phí học viên đóng", "<span style=\"color:#cbd5e1;\">" + escapeHtml(formattedGross) + "</span> <span style=\"color:#64748b;font-size:12px;font-weight:400;\">(Đã khóa Escrow)</span>", false)
                                + detailRow("Thù lao thực nhận (" + mentorSharePct + "%)", "<span style=\"color:#34d399;font-size:16px;font-weight:800;\">" + escapeHtml(formattedNet) + "</span> <span style=\"color:#6ee7b7;font-size:12px;font-weight:400;\">(Sau phí nền tảng " + feePct + "%)</span>", false)
                                + detailRow("Mã lịch hẹn", "<span style=\"color:#38bdf8;font-family:monospace;\">#" + escapeHtml(bookingId) + "</span>", true)
                );

        String html = buildUnifiedEmailLayout(
                EmailAccent.EMERALD,
                MENTOR_PORTAL_SUBTITLE,
                dateStr + " · " + timeRangeStr + " · Thù lao thực nhận dự kiến " + formattedNet + " (" + mentorSharePct + "%).",
                "✨ LỊCH DẠY MỚI · HỌC PHÍ ĐÃ KÝ QUỸ",
                "Bạn Có Lịch Dạy Mới",
                "Xin chào <strong style=\"color:#ffffff;\">" + escapeHtml(greetingMentor) + "</strong>, học viên <strong style=\"color:#6ee7b7;\">" + escapeHtml(studentName) + "</strong> vừa thanh toán ký quỹ và đặt lịch học với bạn.",
                body,
                "📋 Xem & Chấp Nhận Lịch Dạy",
                frontendUrl("/mentor/sessions?tab=Requests"),
                "Mở Bảng điều khiển Giảng viên →",
                frontendUrl("/mentor/dashboard")
        );

        sendEmailDirect(mentorEmail, "[DynForge] Bạn có lịch dạy mới từ học viên " + studentName + " - Môn " + courseCode, html);
    }

    @Async
    public void sendMentorNewBookingEmail(
            String mentorEmail,
            String mentorName,
            String menteeName,
            String menteeEmail,
            String bookingId,
            String roomId,
            String courseCode,
            String courseName,
            String formatStr,
            Instant startAt,
            int durationMin,
            long earningsAmount
    ) {
        sendMentorNewBookingEmail(mentorEmail, mentorName, menteeName, menteeEmail, bookingId, roomId,
                courseCode, courseName, formatStr, startAt, durationMin, earningsAmount, 0.15);
    }

    @Async
    public void sendMentorNewBookingEmail(
            String mentorEmail,
            String mentorName,
            String menteeName,
            String menteeEmail,
            String bookingId,
            String courseCode,
            String courseName,
            String formatStr,
            Instant startAt,
            int durationMin,
            long earningsAmount
    ) {
        sendMentorNewBookingEmail(mentorEmail, mentorName, menteeName, menteeEmail, bookingId, null,
                courseCode, courseName, formatStr, startAt, durationMin, earningsAmount, 0.15);
    }

    // ── 4. Reschedule, Cancellation & Post-Session Reminder Emails ─────────────

    @Async
    public void sendRescheduleNotificationToMentor(
            String mentorEmail,
            String mentorName,
            String menteeName,
            String bookingId,
            String roomId,
            String courseCode,
            Instant oldStartAt,
            Instant newStartAt,
            int durationMin
    ) {
        if (mentorEmail == null || mentorEmail.isBlank()) return;

        String oldTimeStr = formatVnDateTimeRange(oldStartAt, durationMin);
        String newTimeStr = formatVnDateTimeRange(newStartAt, durationMin);
        String safeMentor = escapeHtml(mentorName != null && !mentorName.isBlank() ? mentorName : "Mentor");
        String safeMentee = escapeHtml(menteeName != null && !menteeName.isBlank() ? menteeName : "Học viên");
        String safeCourse = escapeHtml(courseCode != null ? courseCode : "");

        if (!isConfigured()) {
            log.info("[Reschedule Notice] (Mail not configured) Booking #{} rescheduled by {}. Old: {}, New: {}",
                    bookingId, menteeName, oldTimeStr, newTimeStr);
            return;
        }

        String body = """
                <div style="background-color:#081b38;background-image:linear-gradient(180deg,#081b38 0%,#081b38 100%);border:1.5px solid #06b6d4;border-radius:16px;padding:18px 20px;">
                  <div style="font-size:11px;font-weight:800;color:#67e8f9;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:12px;">SO SÁNH THỜI GIAN MỚI (GMT+7)</div>
                  <div style="padding:10px 12px;background-color:#0b152d;border-radius:10px;margin-bottom:10px;">
                    <div style="font-size:11px;color:#94a3b8;">LỊCH CŨ</div>
                    <div style="font-size:13px;color:#f87171;text-decoration:line-through;margin-top:2px;">{{OLD_TIME}}</div>
                  </div>
                  <div style="padding:12px;background-color:#083344;border:1px solid #0284c7;border-radius:10px;">
                    <div style="font-size:11px;color:#67e8f9;font-weight:700;">LỊCH HỌC MỚI CHÍNH THỨC</div>
                    <div style="font-size:15px;color:#ffffff;font-weight:800;margin-top:2px;">{{NEW_TIME}}</div>
                    <div style="font-size:12px;color:#cbd5e1;margin-top:4px;">Thời lượng: {{DURATION}} phút · Booking #{{BOOKING_ID}}</div>
                  </div>
                </div>
                """
                .replace("{{OLD_TIME}}", escapeHtml(oldTimeStr))
                .replace("{{NEW_TIME}}", escapeHtml(newTimeStr))
                .replace("{{DURATION}}", String.valueOf(durationMin))
                .replace("{{BOOKING_ID}}", escapeHtml(bookingId));

        String html = buildUnifiedEmailLayout(
                EmailAccent.CYAN,
                MENTOR_PORTAL_SUBTITLE,
                "Học viên đã cập nhật lịch buổi học môn " + courseCode + " sang " + newTimeStr + ".",
                "↻ CẬP NHẬT LỊCH HỌC (≥ 24H)",
                "Học Viên Đã Đổi Lịch Buổi Học",
                "Xin chào <strong style=\"color:#ffffff;\">" + safeMentor + "</strong>, học viên <strong style=\"color:#38bdf8;\">" + safeMentee + "</strong> đã đổi lịch buổi học môn <strong style=\"color:#ffffff;\">" + safeCourse + "</strong>.",
                body,
                "📅 Xem Lịch Dạy Đã Cập Nhật",
                frontendUrl("/mentor/sessions"),
                null, null
        );

        sendEmailDirect(mentorEmail, "[DynForge] Học viên đã đổi lịch buổi học môn " + courseCode, html);
    }

    @Async
    public void sendRescheduleNotificationToMentor(
            String mentorEmail,
            String mentorName,
            String menteeName,
            String bookingId,
            String courseCode,
            Instant oldStartAt,
            Instant newStartAt,
            int durationMin
    ) {
        sendRescheduleNotificationToMentor(mentorEmail, mentorName, menteeName, bookingId, null, courseCode, oldStartAt, newStartAt, durationMin);
    }

    @Async
    public void sendRescheduleRequestToMentor(
            String mentorEmail,
            String mentorName,
            String menteeName,
            String bookingId,
            String courseCode,
            Instant oldStartAt,
            Instant pendingStartAt,
            int durationMin
    ) {
        if (mentorEmail == null || mentorEmail.isBlank()) return;

        String oldTimeStr = formatVnDateTimeRange(oldStartAt, durationMin);
        String pendingTimeStr = formatVnDateTimeRange(pendingStartAt, durationMin);
        String safeMentor = escapeHtml(mentorName != null && !mentorName.isBlank() ? mentorName : "Mentor");
        String safeMentee = escapeHtml(menteeName != null && !menteeName.isBlank() ? menteeName : "Học viên");
        String safeCourse = escapeHtml(courseCode != null ? courseCode : "");

        if (!isConfigured()) {
            log.info("[Reschedule Request] (Mail not configured) Booking #{} reschedule request from {}. Old: {}, Pending: {}",
                    bookingId, menteeName, oldTimeStr, pendingTimeStr);
            return;
        }

        String body = """
                <div style="background-color:#271707;background-image:linear-gradient(180deg,#271707 0%,#271707 100%);border:1.5px solid #f59e0b;border-radius:16px;padding:18px 20px;">
                  <div style="font-size:11px;font-weight:800;color:#fde68a;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:12px;">SO SÁNH THỜI GIAN ĐỀ XUẤT (GMT+7)</div>
                  <div style="padding:10px 12px;background-color:#0b152d;border-radius:10px;margin-bottom:10px;">
                    <div style="font-size:11px;color:#94a3b8;">LỊCH HIỆN TẠI</div>
                    <div style="font-size:13px;color:#cbd5e1;text-decoration:line-through;margin-top:2px;">{{OLD_TIME}}</div>
                  </div>
                  <div style="padding:12px;background-color:#451a03;border:1px solid #d97706;border-radius:10px;">
                    <div style="font-size:11px;color:#fde68a;font-weight:700;">KHUNG GIỜ ĐỀ XUẤT MỚI</div>
                    <div style="font-size:15px;color:#ffffff;font-weight:800;margin-top:2px;">{{PENDING_TIME}}</div>
                    <div style="font-size:12px;color:#fde68a;margin-top:4px;">Thời lượng: {{DURATION}} phút · Booking #{{BOOKING_ID}}</div>
                  </div>
                </div>
                """
                .replace("{{OLD_TIME}}", escapeHtml(oldTimeStr))
                .replace("{{PENDING_TIME}}", escapeHtml(pendingTimeStr))
                .replace("{{DURATION}}", String.valueOf(durationMin))
                .replace("{{BOOKING_ID}}", escapeHtml(bookingId));

        String html = buildUnifiedEmailLayout(
                EmailAccent.AMBER,
                MENTOR_PORTAL_SUBTITLE,
                "Học viên xin đổi lịch môn " + courseCode + " sang " + pendingTimeStr + ". Vui lòng phản hồi.",
                "⏳ CHỜ PHÊ DUYỆT ĐỔI LỊCH",
                "Học Viên Xin Đổi Giờ Học",
                "Xin chào <strong style=\"color:#ffffff;\">" + safeMentor + "</strong>, học viên <strong style=\"color:#fde68a;\">" + safeMentee + "</strong> đã gửi yêu cầu đổi lịch môn <strong style=\"color:#ffffff;\">" + safeCourse + "</strong> trong khung 12h – 24h trước buổi học.",
                body,
                "⚡ Xem & Phản Hồi Yêu Cầu",
                frontendUrl("/mentor/sessions?tab=Reschedule"),
                null, null
        );

        sendEmailDirect(mentorEmail, "[DynForge] Yêu cầu đổi lịch học môn " + courseCode + " từ " + (menteeName != null ? menteeName : "học viên"), html);
    }

    @Async
    public void sendRescheduleResponseToMentee(
            String menteeEmail,
            String menteeName,
            String mentorName,
            String bookingId,
            String courseCode,
            boolean accepted,
            Instant originalStartAt,
            Instant newStartAt,
            int durationMin
    ) {
        if (menteeEmail == null || menteeEmail.isBlank()) return;

        String formattedTimeStr = formatVnDateTimeRange(newStartAt, durationMin);
        String safeMentee = escapeHtml(menteeName != null && !menteeName.isBlank() ? menteeName : "Học viên");
        String safeMentor = escapeHtml(mentorName != null && !mentorName.isBlank() ? mentorName : "Mentor");
        String safeCourse = escapeHtml(courseCode != null ? courseCode : "");

        if (!isConfigured()) {
            log.info("[Reschedule Response] (Mail not configured) Booking #{}: Mentor {} {} reschedule. Time: {}",
                    bookingId, mentorName, accepted ? "ACCEPTED" : "DECLINED", formattedTimeStr);
            return;
        }

        String html;
        if (accepted) {
            String body = """
                    <div style="background-color:#062620;background-image:linear-gradient(180deg,#062620 0%,#062620 100%);border:1.5px solid #10b981;border-radius:16px;padding:18px 20px;">
                      <div style="font-size:11px;font-weight:800;color:#6ee7b7;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:8px;">LỊCH HỌC CHÍNH THỨC MỚI (GMT+7)</div>
                      <div style="font-size:16px;font-weight:800;color:#ffffff;">{{TIME_STR}}</div>
                      <div style="font-size:12px;color:#a7f3d0;margin-top:6px;">Thời lượng: {{DURATION}} phút · Booking #{{BOOKING_ID}}</div>
                    </div>
                    """
                    .replace("{{TIME_STR}}", escapeHtml(formattedTimeStr))
                    .replace("{{DURATION}}", String.valueOf(durationMin))
                    .replace("{{BOOKING_ID}}", escapeHtml(bookingId));

            html = buildUnifiedEmailLayout(
                    EmailAccent.EMERALD,
                    DEFAULT_PORTAL_SUBTITLE,
                    "Lịch học mới chính thức môn " + courseCode + ": " + formattedTimeStr,
                    "✓ ĐỔI LỊCH ĐƯỢC CHẤP NHẬN",
                    "Lịch Học Mới Đã Được Xác Nhận",
                    "Xin chào <strong style=\"color:#ffffff;\">" + safeMentee + "</strong>, Mentor <strong style=\"color:#6ee7b7;\">" + safeMentor + "</strong> đã đồng ý yêu cầu đổi lịch buổi học môn <strong style=\"color:#ffffff;\">" + safeCourse + "</strong> của bạn.",
                    body,
                    "📅 Xem Lịch Học Mới",
                    frontendUrl("/dashboard/sessions"),
                    null, null
            );
        } else {
            String body = """
                    <div style="background-color:#280b10;background-image:linear-gradient(180deg,#280b10 0%,#280b10 100%);border:1.5px solid #ef4444;border-radius:16px;padding:18px 20px;">
                      <div style="font-size:11px;font-weight:800;color:#fecaca;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:8px;">THỜI GIAN GIỮ NGUYÊN (GMT+7)</div>
                      <div style="font-size:16px;font-weight:800;color:#ffffff;">{{TIME_STR}}</div>
                      <div style="font-size:12px;color:#fca5a5;margin-top:6px;">Booking #{{BOOKING_ID}} · Bạn có thể nhắn tin trực tiếp với Mentor để trao đổi thêm.</div>
                    </div>
                    """
                    .replace("{{TIME_STR}}", escapeHtml(formattedTimeStr))
                    .replace("{{BOOKING_ID}}", escapeHtml(bookingId));

            html = buildUnifiedEmailLayout(
                    EmailAccent.ROSE,
                    DEFAULT_PORTAL_SUBTITLE,
                    "Mentor không thể sắp xếp giờ mới — lịch học môn " + courseCode + " giữ nguyên mốc cũ.",
                    "✕ YÊU CẦU ĐỔI LỊCH BỊ TỪ CHỐI",
                    "Lịch Học Giữ Nguyên Mốc Cũ",
                    "Xin chào <strong style=\"color:#ffffff;\">" + safeMentee + "</strong>, Mentor <strong style=\"color:#ffffff;\">" + safeMentor + "</strong> chưa thể sắp xếp khung giờ mới bạn đề xuất cho môn <strong style=\"color:#ffffff;\">" + safeCourse + "</strong>.",
                    body,
                    "📅 Xem Lịch Học Trên Dashboard",
                    frontendUrl("/dashboard/sessions"),
                    "Nhắn tin trao đổi với Mentor →",
                    frontendUrl("/messages")
            );
        }

        String subject = accepted
                ? "[DynForge] Mentor đã chấp nhận yêu cầu đổi lịch môn " + courseCode
                : "[DynForge] Mentor đã từ chối yêu cầu đổi lịch môn " + courseCode;

        sendEmailDirect(menteeEmail, subject, html);
    }

    @Async
    public void sendCancellationNotification(
            String recipientEmail,
            String recipientName,
            String actorName,
            String bookingId,
            String courseCode,
            String refundDetail
    ) {
        sendCancellationNotification(recipientEmail, recipientName, actorName, bookingId, courseCode, refundDetail, false);
    }

    @Async
    public void sendCancellationNotification(
            String recipientEmail,
            String recipientName,
            String actorName,
            String bookingId,
            String courseCode,
            String refundDetail,
            boolean recipientIsMentor
    ) {
        if (recipientEmail == null || recipientEmail.isBlank()) return;

        if (!isConfigured()) {
            log.info("[Cancellation Notice] (Mail not configured) Booking #{} cancelled by {} (recipientIsMentor={}). Details: {}",
                    bookingId, actorName, recipientIsMentor, refundDetail);
            return;
        }

        String safeRecipient = escapeHtml(recipientName != null && !recipientName.isBlank() ? recipientName : "Bạn");
        String safeActor = escapeHtml(actorName != null && !actorName.isBlank() ? actorName : "Hệ thống");
        String safeCourse = escapeHtml(courseCode != null ? courseCode : "");
        String safeDetail = escapeHtml(refundDetail != null ? refundDetail : "");

        String body = """
                <div style="background-color:#280b10;background-image:linear-gradient(180deg,#280b10 0%,#280b10 100%);border:1.5px solid #ef4444;border-radius:16px;padding:18px 20px;">
                  <div style="font-size:11px;font-weight:800;color:#fecaca;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:8px;">CHI TIẾT XỬ LÝ KÝ QUỸ ESCROW</div>
                  <p style="margin:0;font-size:14px;color:#ffffff;line-height:1.6;">{{DETAIL}}</p>
                  <div style="font-size:12px;color:#fca5a5;margin-top:8px;">Mã lịch hẹn: #{{BOOKING_ID}}</div>
                </div>
                """
                .replace("{{DETAIL}}", safeDetail)
                .replace("{{BOOKING_ID}}", escapeHtml(bookingId));

        String ctaText = recipientIsMentor ? "💼 Xem Ví & Thu Nhập Mentor" : "💳 Kiểm Tra Ví DynForge";
        String ctaUrl = recipientIsMentor ? frontendUrl("/mentor/earnings") : frontendUrl("/dashboard/wallet");
        String secondaryText = recipientIsMentor ? "Xem danh sách buổi dạy →" : "Tìm Mentor khác →";
        String secondaryUrl = recipientIsMentor ? frontendUrl("/mentor/sessions?tab=Cancelled") : frontendUrl("/mentors");

        String html = buildUnifiedEmailLayout(
                EmailAccent.ROSE,
                recipientIsMentor ? MENTOR_PORTAL_SUBTITLE : DEFAULT_PORTAL_SUBTITLE,
                "Buổi học môn " + courseCode + " đã được hủy. " + (refundDetail != null ? refundDetail : ""),
                "✕ THÔNG BÁO HỦY BUỔI HỌC",
                "Buổi Học Đã Được Hủy",
                "Xin chào <strong style=\"color:#ffffff;\">" + safeRecipient + "</strong>, buổi học môn <strong style=\"color:#ffffff;\">" + safeCourse + "</strong> đã được hủy bởi <strong style=\"color:#ffffff;\">" + safeActor + "</strong>.",
                body,
                ctaText,
                ctaUrl,
                secondaryText,
                secondaryUrl
        );

        sendEmailDirect(recipientEmail, "[DynForge] Thông báo hủy buổi học môn " + courseCode, html);
    }

    @Async
    public void sendMentorMarkTaughtReminder(
            String mentorEmail,
            String mentorName,
            String bookingId,
            String courseCode,
            int hoursElapsed
    ) {
        if (mentorEmail == null || mentorEmail.isBlank()) return;

        if (!isConfigured()) {
            log.info("[Mark-Taught Reminder] (Mail not configured) Booking #{} course {} past {}h for mentor {}",
                    bookingId, courseCode, hoursElapsed, mentorEmail);
            return;
        }

        boolean urgent = hoursElapsed >= 12;
        String safeMentor = escapeHtml(mentorName != null && !mentorName.isBlank() ? mentorName : "Mentor");
        String safeCourse = escapeHtml(courseCode != null ? courseCode : "");

        String body = urgent
                ? """
                  <div style="background-color:#280b10;background-image:linear-gradient(180deg,#280b10 0%,#280b10 100%);border:1.5px solid #ef4444;border-radius:16px;padding:18px 20px;color:#fecaca;font-size:13px;line-height:1.65;">
                    <strong style="color:#ffffff;display:block;margin-bottom:6px;">⚠️ CẢNH BÁO QUAN TRỌNG:</strong>
                    Buổi học đã kết thúc được <strong>{{HOURS}} tiếng</strong>. Nếu bạn không bấm <strong>Xác nhận đã dạy (Mark Taught)</strong> trước mốc <strong>24 tiếng</strong> sau khi buổi học kết thúc, hệ thống sẽ tự động coi là <strong>No-show (vắng mặt)</strong> và hoàn tiền 100% về ví học viên!
                  </div>
                  """.replace("{{HOURS}}", String.valueOf(hoursElapsed))
                : """
                  <div style="background-color:#271707;background-image:linear-gradient(180deg,#271707 0%,#271707 100%);border:1.5px solid #f59e0b;border-radius:16px;padding:18px 20px;color:#fde68a;font-size:13px;line-height:1.65;">
                    Vui lòng mở tab <strong>Đã nhận</strong> trên danh sách buổi dạy và bấm <strong>Xác nhận đã dạy (Mark Taught)</strong> để hoàn tất buổi học và mở khóa tiền thù lao ký quỹ.
                  </div>
                  """;

        String subject = urgent
                ? "[DynForge - CẢNH BÁO] Xác nhận buổi dạy môn " + courseCode + " trước mốc 24h (No-show)"
                : "[DynForge] Nhắc nhở: Xác nhận đã dạy buổi học môn " + courseCode;

        String html = buildUnifiedEmailLayout(
                urgent ? EmailAccent.ROSE : EmailAccent.AMBER,
                MENTOR_PORTAL_SUBTITLE,
                urgent
                        ? "Chỉ còn chưa đầy 12 giờ trước khi hệ thống tự động hoàn tiền No-show cho học viên!"
                        : "Bấm 'Đã dạy xong' để bắt đầu giải ngân thù lao về ví Mentor của bạn.",
                urgent ? "🚨 CẢNH BÁO TRƯỚC MỐC 24H NO-SHOW" : "⏰ NHẮC NHỞ XÁC NHẬN BUỔI DẠY",
                urgent ? "Sắp Hết Hạn Xác Nhận Đã Dạy!" : "Đừng Quên Bấm \"Đã Dạy Xong\"",
                "Xin chào Mentor <strong style=\"color:#ffffff;\">" + safeMentor + "</strong>, buổi dạy môn <strong style=\"color:#ffffff;\">" + safeCourse + "</strong> (Mã <span style=\"color:#38bdf8;font-family:monospace;\">#" + escapeHtml(bookingId) + "</span>) đã kết thúc được <strong style=\"color:" + (urgent ? "#fca5a5" : "#fde68a") + ";\">" + hoursElapsed + " tiếng</strong> nhưng bạn chưa xác nhận hoàn tất.",
                body,
                "✓ Đến Danh Sách Buổi Dạy Ngay",
                frontendUrl("/mentor/sessions?tab=Accepted"),
                null, null
        );

        sendEmailDirect(mentorEmail, subject, html);
    }

    // ── 5. Mentor Verification Decision Emails (Approved & Rejected) ───────────

    @Async
    public void sendMentorApprovalSuccessEmail(
            String mentorEmail,
            String mentorName,
            String courseCode,
            String claimedGrade,
            String adminNote
    ) {
        if (mentorEmail == null || mentorEmail.isBlank()) {
            log.warn("Cannot send mentor approval email: mentor email is empty");
            return;
        }

        ZonedDateTime nowVn = ZonedDateTime.now(VN_ZONE);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("HH:mm - EEEE, 'ngày' dd/MM/yyyy", VI_LOCALE);
        String rawApprovedAt = nowVn.format(formatter);
        String approvedAtStr = (rawApprovedAt != null && !rawApprovedAt.isEmpty())
                ? Character.toUpperCase(rawApprovedAt.charAt(0)) + rawApprovedAt.substring(1)
                : "";

        String greetingMentor = (mentorName != null && !mentorName.isBlank()) ? mentorName.trim() : "Giảng viên";
        String effectiveCourse = (courseCode != null && !courseCode.isBlank()) ? courseCode.trim() : "Chuyên môn học thuật";
        String effectiveGrade = (claimedGrade != null && !claimedGrade.isBlank()) ? claimedGrade.trim() : "Đạt chuẩn";
        String effectiveNote = (adminNote != null && !adminNote.isBlank())
                ? adminNote.trim()
                : "Hồ sơ và chứng chỉ của bạn đã được kiểm tra tính hợp lệ và đáp ứng đầy đủ tiêu chuẩn giảng dạy của DynForge.";

        if (!isConfigured()) {
            log.info("[Mentor Approval Email] (Mail not configured) Mentor {} ({}) approved for course {} with grade {}",
                    greetingMentor, mentorEmail, effectiveCourse, effectiveGrade);
            return;
        }

        String profileUrl = frontendUrl("/mentor/profile");
        String availabilityUrl = frontendUrl("/mentor/availability");

        String body = """
                <div style="background-color:#062620;background-image:linear-gradient(180deg,#062620 0%,#062620 100%);border:1.5px solid #10b981;border-radius:16px;padding:18px 20px;margin-bottom:16px;">
                  <div style="font-size:11px;font-weight:800;color:#6ee7b7;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:8px;">🎖️ THÔNG TIN PHÊ DUYỆT CHUYÊN MÔN</div>
                  <table width="100%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;">
                    {{ROWS}}
                  </table>
                </div>

                <div style="background-color:#0b152d;border-left:3px solid #10b981;border-radius:12px;padding:16px 18px;font-size:13px;color:#d1fae5;line-height:1.75;">
                  <strong style="color:#6ee7b7;display:block;margin-bottom:6px;">🚀 3 bước nhận buổi dạy đầu tiên:</strong>
                  1. Hoàn thiện tiểu sử (Bio) &amp; ảnh đại diện tại <a href="{{PROFILE_URL}}" target="_blank" style="color:#38bdf8;text-decoration:underline;">Hồ sơ Mentor</a>.<br/>
                  2. Bật các khung giờ rảnh hàng tuần tại <a href="{{AVAILABILITY_URL}}" target="_blank" style="color:#38bdf8;text-decoration:underline;">Quản lý lịch rảnh</a>.<br/>
                  3. Nhận thông báo tức thì khi học viên đặt lịch &amp; thanh toán ký quỹ Escrow.
                </div>
                """
                .replace("{{ROWS}}",
                        detailRow("Môn phê chuẩn", escapeHtml(effectiveCourse) + " <span style=\"display:inline-block;background:#064e3b;border:1px solid #059669;color:#6ee7b7;font-size:11px;padding:2px 8px;border-radius:6px;margin-left:6px;\">✓ ĐÃ CHỨNG THỰC</span>", false)
                                + detailRow("Điểm số / Xếp loại", "<span style=\"color:#38bdf8;\">" + escapeHtml(effectiveGrade) + "</span>", false)
                                + detailRow("Thời điểm phê duyệt", escapeHtml(approvedAtStr) + " (GMT+7)", false)
                                + detailRow("Ghi chú Admin", "<span style=\"color:#cbd5e1;font-weight:400;\">" + escapeHtml(effectiveNote) + "</span>", true)
                )
                .replace("{{PROFILE_URL}}", escapeHtml(profileUrl))
                .replace("{{AVAILABILITY_URL}}", escapeHtml(availabilityUrl));

        String html = buildUnifiedEmailLayout(
                EmailAccent.EMERALD,
                MENTOR_PORTAL_SUBTITLE,
                "Hồ sơ Mentor môn " + effectiveCourse + " đã được phê duyệt — Bảng điều khiển giảng dạy đã mở khóa!",
                "🎉 HỒ SƠ ĐÃ ĐƯỢC DUYỆT CHÍNH THỨC",
                "Chúc Mừng! Bạn Đã Là Mentor DynForge",
                "Xin chào <strong style=\"color:#ffffff;\">" + escapeHtml(greetingMentor) + "</strong>, hồ sơ chuyên môn môn <strong style=\"color:#6ee7b7;\">" + escapeHtml(effectiveCourse) + "</strong> của bạn đã được Ban Quản Trị DynForge phê duyệt thành công.",
                body,
                "🚀 Mở Bảng Điều Khiển Mentor",
                frontendUrl("/mentor/dashboard"),
                "Thiết lập khung giờ rảnh & học phí →",
                availabilityUrl
        );

        sendEmailDirect(mentorEmail, "[DynForge] Chúc mừng! Hồ sơ Mentor môn " + effectiveCourse + " của bạn đã được phê duyệt", html);
    }

    @Async
    public void sendMentorRejectionEmail(
            String mentorEmail,
            String mentorName,
            String courseCode,
            String rejectionReason
    ) {
        if (mentorEmail == null || mentorEmail.isBlank()) return;

        String greeting = (mentorName != null && !mentorName.isBlank()) ? mentorName.trim() : "Bạn";
        String effectiveCourse = (courseCode != null && !courseCode.isBlank()) ? courseCode.trim() : "Chuyên môn học thuật";
        String reason = (rejectionReason != null && !rejectionReason.isBlank())
                ? rejectionReason.trim()
                : "Hồ sơ hoặc tài liệu minh chứng chưa đáp ứng đầy đủ tiêu chuẩn xác thực của DynForge.";

        if (!isConfigured()) {
            log.info("[Mentor Rejection Email] (Mail not configured) Rejection notification sent to {}: Course={}, Reason={}",
                    mentorEmail, effectiveCourse, reason);
            return;
        }

        String body = """
                <div style="background-color:#280b10;background-image:linear-gradient(180deg,#280b10 0%,#280b10 100%);border:1.5px solid #ef4444;border-radius:16px;padding:18px 20px;margin-bottom:16px;">
                  <div style="font-size:11px;font-weight:800;color:#fca5a5;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:8px;">LÝ DO TỪ BAN KIỂM DUYỆT</div>
                  <p style="margin:0;font-size:14px;color:#ffffff;line-height:1.6;">{{REASON}}</p>
                </div>
                <div style="background-color:#0b152d;border:1px solid #1e293b;border-radius:12px;padding:14px 16px;font-size:12px;color:#94a3b8;line-height:1.6;">
                  💡 Bạn hoàn toàn có thể cập nhật lại ảnh bảng điểm / minh chứng rõ nét và nộp lại đơn xét duyệt bất kỳ lúc nào.
                </div>
                """
                .replace("{{REASON}}", escapeHtml(reason));

        String html = buildUnifiedEmailLayout(
                EmailAccent.ROSE,
                MENTOR_PORTAL_SUBTITLE,
                "Xem lý do từ Ban Kiểm Duyệt và hướng dẫn cập nhật minh chứng để nộp lại hồ sơ Mentor.",
                "📋 KẾT QUẢ XÉT DUYỆT HỒ SƠ",
                "Hồ Sơ Mentor Cần Bổ Sung Minh Chứng",
                "Xin chào <strong style=\"color:#ffffff;\">" + escapeHtml(greeting) + "</strong>, cảm ơn bạn đã nộp đơn đăng ký Mentor môn <strong style=\"color:#ffffff;\">" + escapeHtml(effectiveCourse) + "</strong>. Hiện Ban Quản Trị chưa thể phê duyệt hồ sơ do lý do sau:",
                body,
                "🔄 Cập Nhật & Nộp Lại Hồ Sơ",
                frontendUrl("/become-a-mentor/apply"),
                null, null
        );

        sendEmailDirect(mentorEmail, "[DynForge] Thông báo kết quả xét duyệt hồ sơ Mentor môn " + effectiveCourse, html);
    }

    private void sendEmailDirect(String to, String subject, String htmlContent) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
            String sender = (fromEmail != null && !fromEmail.isBlank()) ? fromEmail : username;
            helper.setFrom(sender, senderName);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);
            mailSender.send(message);
            log.info("Email '{}' sent successfully to {}", subject, to);
        } catch (Exception e) {
            log.error("Failed to send email '{}' to {}: {}", subject, to, e.getMessage());
        }
    }
}
