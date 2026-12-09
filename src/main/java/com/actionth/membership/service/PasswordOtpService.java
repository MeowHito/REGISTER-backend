package com.actionth.membership.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.actionth.membership.exception.ValidationException;
import com.actionth.membership.model.User;
import com.actionth.membership.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 4-digit e-mail OTP for "forgot password" and for the first password of an account moved over
 * from the old system. Codes live in Redis only. A 4-digit code is guessable, so guessing is capped
 * per code and per day, and sending is rate limited, before any code is compared.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordOtpService {

    static final int CODE_TTL_MINUTES = 10;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final int MAX_SENDS_PER_HOUR = 5;
    private static final int MAX_WRONG_PER_CODE = 5;
    private static final int MAX_WRONG_PER_DAY = 15;
    private static final int MIN_PASSWORD_LENGTH = 8;

    private static final String KEY = "pwotp:";

    private final RedissonClient redisson;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final SecureRandom random = new SecureRandom();

    /**
     * Mails a fresh code when the email belongs to an active account. Unknown emails and
     * rate-limited requests are silently ignored, so the caller cannot tell them apart.
     *
     * @return true when the account exists and is active (a code was sent now or recently)
     */
    public boolean send(String rawEmail, boolean firstPassword) {
        String email = normalize(rawEmail);
        if (email == null) {
            return false;
        }
        Optional<User> found = userRepository.findByEmail(email);
        if (found.isEmpty() || !Boolean.TRUE.equals(found.get().getActive())) {
            return false;
        }
        User user = found.get();

        RBucket<String> cooldown = bucket("cooldown:", email);
        if (!cooldown.trySet("1", RESEND_COOLDOWN_SECONDS, TimeUnit.SECONDS)) {
            return true;
        }
        RAtomicLong hourly = counter("hour:", email);
        long sentThisHour = hourly.incrementAndGet();
        if (sentThisHour == 1) {
            hourly.expire(1, TimeUnit.HOURS);
        }
        if (sentThisHour > MAX_SENDS_PER_HOUR) {
            log.warn("Password OTP send limit reached for user {}", user.getId());
            return true;
        }

        String code = String.format("%04d", random.nextInt(10_000));
        bucket("code:", email).set(code, CODE_TTL_MINUTES, TimeUnit.MINUTES);
        counter("wrong:", email).delete();
        emailService.sendPasswordOtpMail(user.getEmail(), displayName(user), code, firstPassword);
        return true;
    }

    /**
     * True for an active account that has no password yet (moved over from the old system, or
     * made by social login). The login page asks this as soon as an email is typed.
     */
    public boolean needsFirstPassword(String rawEmail) {
        String email = normalize(rawEmail);
        if (email == null) {
            return false;
        }
        return userRepository.findByEmail(email)
                .filter(u -> Boolean.TRUE.equals(u.getActive()))
                .map(u -> u.getPassword() == null || u.getPassword().isEmpty())
                .orElse(false);
    }

    /** Mails a first-password code when the account has no password yet. */
    public boolean sendIfPasswordMissing(String rawEmail) {
        try {
            return needsFirstPassword(rawEmail) && send(rawEmail, true);
        } catch (Exception e) {
            log.error("Password OTP for a passwordless account failed", e);
            return false;
        }
    }

    /** Checks the code without using it up. Throws a Thai message when it is wrong or expired. */
    public void verify(String rawEmail, String code) {
        check(normalize(rawEmail), code);
    }

    /** Checks the code, sets the new password and burns the code. Returns the account's email. */
    public String resetPassword(String rawEmail, String code, String newPassword) {
        if (newPassword == null || newPassword.length() < MIN_PASSWORD_LENGTH
                || !newPassword.matches("^(?=.*[a-zA-Z])(?=.*\\d).+$")) {
            throw new ValidationException("รหัสผ่านต้องมีอย่างน้อย 8 ตัวอักษร โดยมีทั้งตัวอักษรและตัวเลข");
        }
        String email = normalize(rawEmail);
        check(email, code);
        User user = userRepository.findByEmail(email)
                .filter(u -> Boolean.TRUE.equals(u.getActive()))
                .orElseThrow(() -> new ValidationException("ไม่พบบัญชีผู้ใช้"));
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        bucket("code:", email).delete();
        counter("wrong:", email).delete();
        return user.getEmail();
    }

    private void check(String email, String code) {
        if (email == null) {
            throw new ValidationException("กรุณากรอกอีเมล");
        }
        RAtomicLong daily = counter("daily:", email);
        if (daily.get() >= MAX_WRONG_PER_DAY) {
            throw new ValidationException("กรอกรหัสผิดเกินจำนวนครั้งที่กำหนด กรุณาลองใหม่ในวันถัดไป หรือติดต่อเจ้าหน้าที่");
        }
        RBucket<String> stored = bucket("code:", email);
        String expected = stored.get();
        if (expected == null) {
            throw new ValidationException("รหัสหมดอายุหรือไม่ถูกต้อง กรุณากดส่งรหัสใหม่");
        }
        String given = code == null ? "" : code.replaceAll("\\D", "");
        if (MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8))) {
            return;
        }
        if (daily.incrementAndGet() == 1) {
            daily.expire(1, TimeUnit.DAYS);
        }
        RAtomicLong wrong = counter("wrong:", email);
        long wrongForCode = wrong.incrementAndGet();
        wrong.expire(CODE_TTL_MINUTES, TimeUnit.MINUTES);
        if (wrongForCode >= MAX_WRONG_PER_CODE) {
            stored.delete();
            wrong.delete();
            throw new ValidationException("กรอกรหัสผิดหลายครั้ง รหัสนี้ใช้ไม่ได้แล้ว กรุณากดส่งรหัสใหม่");
        }
        throw new ValidationException("รหัสไม่ถูกต้อง (เหลือโอกาสอีก " + (MAX_WRONG_PER_CODE - wrongForCode) + " ครั้ง)");
    }

    private RBucket<String> bucket(String kind, String email) {
        return redisson.getBucket(KEY + kind + email, StringCodec.INSTANCE);
    }

    private RAtomicLong counter(String kind, String email) {
        return redisson.getAtomicLong(KEY + kind + email);
    }

    private static String normalize(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String displayName(User user) {
        String first = user.getFirstName() != null ? user.getFirstName() : "";
        String last = user.getLastName() != null ? user.getLastName() : "";
        return (first + " " + last).trim();
    }
}
