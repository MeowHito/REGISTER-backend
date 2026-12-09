package com.actionth.membership.model.request;

import lombok.Data;

@Data
public class PasswordOtpRequest {

    private String email;

    /** The 4-digit code from the email. */
    private String otp;

    /** New password; only for the reset call. */
    private String npw;
}
