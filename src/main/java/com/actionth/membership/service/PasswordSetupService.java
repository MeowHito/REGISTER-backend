package com.actionth.membership.service;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.actionth.membership.model.User;
import com.actionth.membership.model.UserToken;
import com.actionth.membership.repository.UserRepository;
import com.actionth.membership.repository.UserTokenRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Accounts brought over from the old register system (and social-login accounts) have no
 * password. When one of them tries to log in with a password, instead of a plain "wrong
 * password" we mail them a set-password link, the same token flow as "forgot password".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordSetupService {

    /** One mail per account per window, so hammering the login button cannot flood an inbox. */
    private static final int RESEND_MINUTES = 5;

    private final UserRepository userRepository;
    private final UserTokenRepository userTokenRepository;
    private final EmailService emailService;

    /**
     * @return true when the email belongs to an active account without a password; a
     *         set-password mail was sent now or within the last few minutes.
     */
    public boolean sendIfPasswordMissing(String email) {
        if (email == null || email.isBlank()) {
            return false;
        }
        try {
            Optional<User> found = userRepository.findByEmail(email.trim());
            if (found.isEmpty()) {
                return false;
            }
            User user = found.get();
            if (!Boolean.TRUE.equals(user.getActive())
                    || (user.getPassword() != null && !user.getPassword().isEmpty())) {
                return false;
            }
            OffsetDateTime cutoff = OffsetDateTime.now().minusMinutes(RESEND_MINUTES);
            if (userTokenRepository.existsByUserIdAndActiveTrueAndCreatedTimeAfter(user.getId(), cutoff)) {
                return true;
            }
            UserToken token = new UserToken();
            token.setUser(user);
            UserToken saved = userTokenRepository.save(token);
            emailService.sendPasswordSetupMail(user.getEmail(), displayName(user), saved.getUuid());
            return true;
        } catch (Exception e) {
            log.error("Password setup mail failed", e);
            return false;
        }
    }

    private static String displayName(User user) {
        String first = user.getFirstName() != null ? user.getFirstName() : "";
        String last = user.getLastName() != null ? user.getLastName() : "";
        return (first + " " + last).trim();
    }
}
