package com.actionth.membership.utils;

import java.util.function.UnaryOperator;

import com.actionth.membership.exception.ValidationException;
import com.actionth.membership.model.User;

/**
 * Validates and normalises an organizer's tax and payout details (taxpayer type, 13-digit tax id,
 * branch, bank account) before they are stored on {@link User}. Every field is optional.
 */
public final class TaxInfoUtils {

    public static final String INDIVIDUAL = "INDIVIDUAL";
    public static final String JURISTIC = "JURISTIC";
    public static final String HEAD_OFFICE = "00000";

    private TaxInfoUtils() {
    }

    /** The values a request carries; null means "not sent". */
    public record TaxInfo(String taxpayerType, String taxId, String branchCode,
            String bankName, String bankAccountName, String bankAccountNo) {
    }

    /**
     * Writes {@code in} onto {@code user}.
     *
     * @param keepUnsent when true a null field leaves the stored value alone (profile updates,
     *                   where an older screen may not send these fields); "" still clears it.
     */
    public static void apply(User user, TaxInfo in, boolean keepUnsent) {
        String type = pick(keepUnsent, in.taxpayerType(), user.getTaxpayerType(), TaxInfoUtils::normaliseType);
        String taxId = pick(keepUnsent, in.taxId(), user.getTaxId(), TaxInfoUtils::normaliseTaxId);
        String branch = pick(keepUnsent, in.branchCode(), user.getBranchCode(), TaxInfoUtils::normaliseBranch);
        // A branch only means something for a juristic person; it defaults to head office.
        if (JURISTIC.equals(type)) {
            if (branch == null) branch = HEAD_OFFICE;
        } else {
            branch = null;
        }

        user.setTaxpayerType(type);
        user.setTaxId(taxId);
        user.setBranchCode(branch);
        user.setBankName(pick(keepUnsent, in.bankName(), user.getBankName(), v -> text(v, 100, "ชื่อธนาคาร")));
        user.setBankAccountName(pick(keepUnsent, in.bankAccountName(), user.getBankAccountName(),
                v -> text(v, 150, "ชื่อบัญชี")));
        user.setBankAccountNo(pick(keepUnsent, in.bankAccountNo(), user.getBankAccountNo(),
                TaxInfoUtils::normaliseAccountNo));
    }

    /** Thai 13-digit id check digit (same rule for citizen ids and juristic tax ids). */
    public static boolean isValidTaxId(String id) {
        if (id == null || !id.matches("\\d{13}")) return false;
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (id.charAt(i) - '0') * (13 - i);
        }
        return (11 - (sum % 11)) % 10 == id.charAt(12) - '0';
    }

    /** "สำนักงานใหญ่" or "สาขาที่ 00001", for documents and exports. */
    public static String branchLabel(String taxpayerType, String branchCode) {
        if (!JURISTIC.equals(taxpayerType)) return "";
        if (branchCode == null || HEAD_OFFICE.equals(branchCode)) return "สำนักงานใหญ่";
        return "สาขาที่ " + branchCode;
    }

    public static String typeLabel(String taxpayerType) {
        if (INDIVIDUAL.equals(taxpayerType)) return "บุคคลธรรมดา";
        if (JURISTIC.equals(taxpayerType)) return "นิติบุคคล";
        return "";
    }

    private static String pick(boolean keepUnsent, String sent, String stored, UnaryOperator<String> normaliser) {
        if (sent == null) return keepUnsent ? stored : null;
        return normaliser.apply(sent);
    }

    private static String blankToNull(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    private static String normaliseType(String v) {
        String t = blankToNull(v);
        if (t == null) return null;
        t = t.toUpperCase();
        if (!INDIVIDUAL.equals(t) && !JURISTIC.equals(t)) {
            throw new ValidationException("ประเภทผู้เสียภาษีไม่ถูกต้อง");
        }
        return t;
    }

    private static String normaliseTaxId(String v) {
        String t = blankToNull(v);
        if (t == null) return null;
        t = t.replaceAll("[\\s-]", "");
        if (!isValidTaxId(t)) {
            throw new ValidationException("เลขประจำตัวผู้เสียภาษีไม่ถูกต้อง กรุณาตรวจสอบเลข 13 หลัก");
        }
        return t;
    }

    private static String normaliseBranch(String v) {
        String t = blankToNull(v);
        if (t == null) return null;
        if (!t.matches("\\d{1,5}")) {
            throw new ValidationException("เลขที่สาขาต้องเป็นตัวเลขไม่เกิน 5 หลัก");
        }
        return String.format("%05d", Integer.parseInt(t));
    }

    private static String normaliseAccountNo(String v) {
        String t = blankToNull(v);
        if (t == null) return null;
        t = t.replaceAll("[\\s-]", "");
        if (!t.matches("\\d{10,15}")) {
            throw new ValidationException("เลขที่บัญชีธนาคารต้องเป็นตัวเลข 10-15 หลัก");
        }
        return t;
    }

    private static String text(String v, int max, String label) {
        String t = blankToNull(v);
        if (t != null && t.length() > max) {
            throw new ValidationException(label + "ยาวเกิน " + max + " ตัวอักษร");
        }
        return t;
    }
}
