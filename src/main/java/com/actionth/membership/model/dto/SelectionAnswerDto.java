package com.actionth.membership.model.dto;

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
        /** FIXED_IMAGE option only: public URL of the picture the runner attached to this choice. */
        private String attachmentUrl;
    }
}
