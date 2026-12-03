package com.actionth.membership.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.actionth.membership.model.User;
import com.actionth.membership.repository.OrderRepository;
import com.actionth.membership.repository.UserRepository;
import com.actionth.membership.utils.ExportDateTimeUtils;
import com.actionth.membership.utils.TaxInfoUtils;

import lombok.RequiredArgsConstructor;

/**
 * Builds the admin "organizer tax" workbook: each organizer's tax and bank details next to the
 * money their events took in a payment-date range, for withholding-tax filing and payouts.
 * Sheets are in the shape {@link ExcelGeneratorService#generateCustomExcelForMultipleSheets} reads.
 */
@Service
@RequiredArgsConstructor
public class OrganizerTaxExportService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String BANGKOK = "กรุงเทพมหานคร";

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    /** Money for one event, or summed for one organizer. */
    private static final class Money {
        int events;
        long orders;
        BigDecimal registration = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal addOn = BigDecimal.ZERO;
        BigDecimal shipping = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal serviceFee = BigDecimal.ZERO;

        void add(Money o) {
            events += o.events;
            orders += o.orders;
            registration = registration.add(o.registration);
            discount = discount.add(o.discount);
            addOn = addOn.add(o.addOn);
            shipping = shipping.add(o.shipping);
            net = net.add(o.net);
            serviceFee = serviceFee.add(o.serviceFee);
        }

        /** orders, registration … grand total, as numeric cells. */
        List<Object> cells() {
            return List.of(orders, money(registration), money(discount), money(addOn), money(shipping),
                    money(net), money(serviceFee), money(net.add(serviceFee)));
        }
    }

    private static final String[] MONEY_COLUMNS = { "จำนวนคำสั่งซื้อ", "ค่าสมัคร", "ส่วนลด", "สินค้าเสริม",
            "ค่าจัดส่ง", "ยอดสุทธิของงาน (ไม่รวมค่าธรรมเนียม)", "ค่าธรรมเนียม Action", "ยอดชำระรวม" };

    private static final String[] PROFILE_COLUMNS = { "ผู้จัดงาน", "ชื่อบริษัท/องค์กร", "ประเภทผู้เสียภาษี",
            "เลขประจำตัวผู้เสียภาษี", "สาขา", "ที่อยู่", "อีเมล", "โทรศัพท์", "ธนาคาร", "ชื่อบัญชี",
            "เลขที่บัญชี" };

    public List<Map<String, Object>> build(OffsetDateTime startDate, OffsetDateTime endDate) {
        List<Map<String, Object>> rows = orderRepository.summarizeOrganizerTax(startDate, endDate);

        // Organizer accounts: every organizer, plus any other account an event points at.
        Map<Integer, User> users = new HashMap<>();
        List<User> organizers = userRepository.findAllOrganizers();
        organizers.forEach(u -> users.put(u.getId(), u));
        List<Integer> others = rows.stream().map(r -> toInt(r.get("organizerId")))
                .filter(id -> id != null && !users.containsKey(id)).distinct().toList();
        userRepository.findAllById(others).forEach(u -> users.put(u.getId(), u));

        // Group events by organizer; events with no linked account group by their typed name.
        Map<String, List<Map<String, Object>>> byOrganizer = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Integer id = toInt(row.get("organizerId"));
            String key = id != null ? "u" + id : "n" + Objects.toString(row.get("organizerNameText"), "");
            byOrganizer.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }

        String period = "ช่วงวันที่ชำระเงิน " + day(startDate) + " - " + day(endDate);
        List<List<Object>> summary = new ArrayList<>();
        List<List<Object>> detail = new ArrayList<>();
        Money grand = new Money();

        for (List<Map<String, Object>> events : byOrganizer.values()) {
            Integer id = toInt(events.get(0).get("organizerId"));
            User user = id != null ? users.get(id) : null;
            String fallbackName = Objects.toString(events.get(0).get("organizerNameText"), "");
            Money total = new Money();
            for (Map<String, Object> ev : events) {
                Money m = money(ev);
                total.add(m);
                List<Object> line = new ArrayList<>();
                line.add(detail.size() + 1);
                line.add(user != null ? personName(user) : fallbackName);
                line.add(user != null ? str(user.getCompanyName()) : "");
                line.add(user != null ? str(user.getTaxId()) : "");
                line.add(Objects.toString(ev.get("contractNo"), ""));
                line.add(Objects.toString(ev.get("eventName"), ""));
                line.addAll(m.cells());
                detail.add(line);
            }
            grand.add(total);

            List<Object> line = new ArrayList<>();
            line.add(summary.size() + 1);
            line.addAll(user != null ? profile(user) : unlinkedProfile(fallbackName));
            line.add(total.events);
            line.addAll(total.cells());
            line.add(user != null ? missing(user) : "ไม่ได้ผูกบัญชีผู้จัดงานกับงาน");
            summary.add(line);
        }

        summary.add(totalRow(PROFILE_COLUMNS.length + 1, grand, true));
        detail.add(totalRow(6, grand, false));

        List<List<Object>> all = new ArrayList<>();
        for (User u : organizers) {
            List<Object> line = new ArrayList<>();
            line.add(all.size() + 1);
            line.addAll(profile(u));
            line.add(Boolean.FALSE.equals(u.getActive()) ? "รออนุมัติ/ปิดใช้งาน" : "ใช้งาน");
            line.add(missing(u));
            all.add(line);
        }

        return List.of(
                sheet("สรุปรายผู้จัดงาน", period,
                        concat(new String[] { "ลำดับ" }, PROFILE_COLUMNS, new String[] { "จำนวนงาน" }, MONEY_COLUMNS,
                                new String[] { "ข้อมูลที่ยังขาด" }),
                        summary),
                sheet("รายงาน", period,
                        concat(new String[] { "ลำดับ", "ผู้จัดงาน", "ชื่อบริษัท/องค์กร", "เลขประจำตัวผู้เสียภาษี",
                                "เลขที่สัญญา", "งาน" }, MONEY_COLUMNS),
                        detail),
                sheet("ผู้จัดงานทั้งหมด", "ข้อมูล ณ วันที่ดาวน์โหลด",
                        concat(new String[] { "ลำดับ" }, PROFILE_COLUMNS,
                                new String[] { "สถานะบัญชี", "ข้อมูลที่ยังขาด" }),
                        all));
    }

    /** "Total" row: blanks up to the money columns, then the sums (plus a trailing blank cell). */
    private static List<Object> totalRow(int leadingCells, Money grand, boolean withEventCount) {
        List<Object> line = new ArrayList<>();
        line.add("รวม");
        for (int i = 1; i < leadingCells; i++) line.add("");
        if (withEventCount) line.add(grand.events);
        line.addAll(grand.cells());
        if (withEventCount) line.add("");
        return line;
    }

    private static Money money(Map<String, Object> row) {
        Money m = new Money();
        m.events = 1;
        m.orders = toLong(row.get("orderCount"));
        m.registration = dec(row.get("registrationFee"));
        m.discount = dec(row.get("discount"));
        m.addOn = dec(row.get("addOnTotal"));
        m.shipping = dec(row.get("shippingFee"));
        m.net = dec(row.get("netTotal"));
        m.serviceFee = dec(row.get("serviceFee"));
        return m;
    }

    private static List<Object> profile(User u) {
        return List.of(personName(u), str(u.getCompanyName()), TaxInfoUtils.typeLabel(u.getTaxpayerType()),
                str(u.getTaxId()), TaxInfoUtils.branchLabel(u.getTaxpayerType(), u.getBranchCode()), address(u),
                str(u.getEmail()), phone(u), str(u.getBankName()), str(u.getBankAccountName()),
                str(u.getBankAccountNo()));
    }

    private static List<Object> unlinkedProfile(String name) {
        List<Object> cells = new ArrayList<>();
        cells.add(name);
        while (cells.size() < PROFILE_COLUMNS.length) cells.add("");
        return cells;
    }

    /** What an organizer still has to fill in before tax documents / payouts can be made. */
    private static String missing(User u) {
        List<String> gaps = new ArrayList<>();
        if (blank(u.getTaxpayerType())) gaps.add("ประเภทผู้เสียภาษี");
        if (blank(u.getTaxId())) gaps.add("เลขผู้เสียภาษี");
        if (blank(u.getAddress()) || blank(u.getProvince()) || blank(u.getZipcode())) gaps.add("ที่อยู่");
        if (blank(u.getBankName()) || blank(u.getBankAccountName()) || blank(u.getBankAccountNo()))
            gaps.add("บัญชีธนาคาร");
        return gaps.isEmpty() ? "ครบ" : String.join(", ", gaps);
    }

    private static String personName(User u) {
        return Stream.of(u.getFirstName(), u.getLastName()).filter(s -> !blank(s))
                .collect(Collectors.joining(" "));
    }

    private static String phone(User u) {
        if (blank(u.getPhone())) return "";
        return blank(u.getPhoneCountryCode()) ? u.getPhone() : u.getPhoneCountryCode() + " " + u.getPhone();
    }

    /** Thai postal style: Bangkok uses แขวง/เขต, elsewhere ต./อ./จ. */
    private static String address(User u) {
        boolean bangkok = BANGKOK.equals(u.getProvince());
        List<String> parts = new ArrayList<>();
        if (!blank(u.getAddress())) parts.add(u.getAddress().trim());
        if (!blank(u.getDistrict())) parts.add((bangkok ? "แขวง" : "ต.") + u.getDistrict());
        if (!blank(u.getAmphoe())) parts.add((bangkok ? "เขต" : "อ.") + u.getAmphoe());
        if (!blank(u.getProvince())) parts.add(bangkok ? u.getProvince() : "จ." + u.getProvince());
        if (!blank(u.getZipcode())) parts.add(u.getZipcode());
        return String.join(" ", parts);
    }

    private static Map<String, Object> sheet(String name, String preHeader, String[] columns, List<List<Object>> data) {
        Map<String, Object> sheet = new HashMap<>();
        sheet.put("sheetName", name);
        sheet.put("preHeader", List.of("รายงานข้อมูลผู้จัดงานสำหรับยื่นภาษี", preHeader));
        sheet.put("columns", columns);
        sheet.put("datas", data);
        return sheet;
    }

    private static String[] concat(String[]... parts) {
        return Arrays.stream(parts).flatMap(Arrays::stream).toArray(String[]::new);
    }

    private static String day(OffsetDateTime d) {
        return ExportDateTimeUtils.toBangkok(d).format(DAY);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal dec(Object v) {
        return v == null ? BigDecimal.ZERO : new BigDecimal(v.toString());
    }

    private static long toLong(Object v) {
        return v instanceof Number n ? n.longValue() : 0L;
    }

    private static Integer toInt(Object v) {
        return v instanceof Number n ? n.intValue() : null;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String str(String s) {
        return s == null ? "" : s;
    }
}
