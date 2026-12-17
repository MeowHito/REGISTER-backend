package com.actionth.membership.model.dto;

import java.util.List;

import lombok.Data;

@Data
public class SelectionAnswerDto {
    private QuestionDto question;
    private Object value;

    @Data
    public static class QuestionDto {
        private String id;
        private String value;
        private String valueEn;
    }

    @Data
    public static class SelectionValueDto {
        private String id;
        private String value;
        private String valueEn;
        private String inputType;
        private String freeTextValue;
        /** Answer to the option's FILE follow-up: public URLs of what the runner attached. */
        private List<String> attachmentUrls;
        /** Answer to the option's TEXT or CHOICE follow-up. */
        private String followUpValue;
    }
}
