package com.actionth.membership.model.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserRegisterDTORequest {

    private String email;
    private String password;
    private String firstName;
    private String lastName;
    private String companyName;
    private String role;

    // Organizer-only, all optional at sign-up.
    private String address;
    private String province;
    private String amphoe;
    private String district;
    private String zipcode;
    private String taxpayerType;
    private String taxId;
    private String branchCode;
    private String bankName;
    private String bankAccountName;
    private String bankAccountNo;

}
