package com.actionth.membership.model.dto;

import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserDto {
    private String id;
    private String email;

    private String firstName;
    private String lastName;
    private String firstNameEn;
    private String lastNameEn;
    private String companyName;
    private String gender;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime birthDate;
    private String phone;
    private String phoneCountryCode;
    private String nationality;
    private String idNo;
    private String healthIssues;
    private String bloodType;

    private String emergencyContact;
    private String emergencyRelation;
    private String emergencyPhone;
    private String emergencyPhoneCountryCode;

    private String prefixPath;
    private String pictureUrl;
    private String signatureUrl;

    private String address;
    private String province;
    private String amphoe;
    private String district;
    private String zipcode;

    private String shippingAddress;
    private String shippingProvince;
    private String shippingAmphoe;
    private String shippingDistrict;
    private String shippingZipcode;

    private String taxpayerType;
    private String taxId;
    private String branchCode;
    private String bankName;
    private String bankAccountName;
    private String bankAccountNo;

    private RoleViewDto role;

    private String thumbPictureUrl;
    private String thumbSignatureUrl;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean isApprover;
    /** Admin-only: may activate organizer sign-ups. */
    private Boolean canApproveOrganizer;
}
