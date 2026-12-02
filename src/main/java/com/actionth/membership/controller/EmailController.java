package com.actionth.membership.controller;

import com.actionth.membership.model.OrderDetail;
import com.actionth.membership.model.Orders;
import com.actionth.membership.model.request.TemplateEmailRequest;
import com.actionth.membership.repository.EmailLogRepository;
import com.actionth.membership.repository.OrderRepository;
import com.actionth.membership.service.EmailService;
import com.actionth.membership.service.EventAccessService;
import com.actionth.membership.service.PaymentWebhookService;
import com.actionth.membership.utils.ContextUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/email")
public class EmailController {

    @Autowired
    private EmailService emailService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EventAccessService eventAccessService;

    @Autowired
    private ContextUtils contextUtils;

    @Autowired
    private EmailLogRepository emailLogRepository;

    @Autowired
    private PaymentWebhookService paymentWebhookService;

    @Value("${app.fe-url}")
    private String feUrl;

    /** The only template a non-admin (a runner finishing a registration) may send. */
    private static final String RUNNER_TEMPLATE = "registration-confirm";

    /** Same subject the registration page used; also how a repeat send for one order is detected. */
    private static final String CONFIRM_SUBJECT_PREFIX = "ชำระเงินการสมัครเข้าร่วมกิจกรรม";


    @Operation(
        summary = "ส่งอีเมลโดยใช้เทมเพลต",
        description = "ส่งอีเมลโดยระบุชื่อเทมเพลตและพารามิเตอร์ต่างๆ ที่ต้องใช้ในเทมเพลตนั้น",
        responses = {
            @ApiResponse(responseCode = "200", description = "Email sent successfully"),
            @ApiResponse(responseCode = "400", description = "Bad Request - Missing required fields"),
            @ApiResponse(responseCode = "500", description = "Internal Server Error")
        }
    )
    @PostMapping("/send")
    public ResponseEntity<String> sendTemplateEmail(@RequestBody TemplateEmailRequest request) {
        if (request.getTo() == null || request.getSubject() == null || request.getTemplateName() == null) {
            return ResponseEntity.badRequest().body("Missing required fields: to, subject, and templateName");
        }

        if (eventAccessService.isCurrentUserAdmin()) {
            emailService.sendGeneralTemplateEmail(request);
            return ResponseEntity.ok("Email queued.");
        }

        // Everyone else may only trigger the confirmation mail of an order they just created. The
        // mail is rebuilt from the saved order: the client's subject, amounts and payment link are
        // ignored, so the endpoint cannot be used to send official-looking mail with a fake link.
        Orders order = findOwnOrderForConfirmation(request);
        if (order == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("No permission to send this email");
        }
        if (emailLogRepository.countByOrderIdAndSubjectStartingWith(order.getUuid(), CONFIRM_SUBJECT_PREFIX) > 0) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Confirmation email already sent for this order");
        }

        String eventName = order.getEvent() != null && order.getEvent().getName() != null
                ? order.getEvent().getName() : "-";
        String base = feUrl.endsWith("/") ? feUrl.substring(0, feUrl.length() - 1) : feUrl;
        String paymentLink = order.getPaymentToken() != null
                ? base + "/registrationLink?token=" + UriUtils.encodeQueryParam(order.getPaymentToken(), StandardCharsets.UTF_8)
                : null;

        TemplateEmailRequest safe = new TemplateEmailRequest();
        safe.setTo(request.getTo().trim());
        safe.setSubject(CONFIRM_SUBJECT_PREFIX + eventName);
        safe.setTemplateName(RUNNER_TEMPLATE);
        safe.setOrderId(order.getUuid());
        safe.setVariables(paymentWebhookService.buildRegistrationConfirmVariables(order, paymentLink));

        emailService.sendGeneralTemplateEmail(safe);
        return ResponseEntity.ok("Email queued.");
    }

    /**
     * The caller's own order, when the request is for its registration-confirm mail, addressed to one
     * of that order's applicants and without cc; otherwise null.
     */
    private Orders findOwnOrderForConfirmation(TemplateEmailRequest request) {
        if (!RUNNER_TEMPLATE.equals(request.getTemplateName())) {
            return null;
        }
        if (request.getCc() != null && !request.getCc().isBlank()) {
            return null;
        }
        Integer userId = contextUtils.getCurrentUserIdOrNull();
        if (userId == null || request.getOrderId() == null || request.getOrderId().isBlank()) {
            return null;
        }
        Orders order = orderRepository.findByUuidOrOrderNo(request.getOrderId()).orElse(null);
        if (order == null || order.getCreatedBy() == null || !userId.equals(order.getCreatedBy().getId())) {
            return null;
        }
        String to = request.getTo().trim();
        for (OrderDetail d : order.getOrderDetails()) {
            if (d.getEmail() != null && d.getEmail().trim().equalsIgnoreCase(to)) {
                return order;
            }
        }
        return null;
    }
}
