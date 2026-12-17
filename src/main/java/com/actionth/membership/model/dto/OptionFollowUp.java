package com.actionth.membership.model.dto;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * What a runner is asked next when they pick one answer of an extra question
 * ("เคยมางานนี้ไหม → เคย → แนบหลักฐาน"). Stored as JSON on {@code eventSelectionOption.followUp}.
 * Null means the answer has no follow-up.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OptionFollowUp {
    /** FILE (attach pictures/files), TEXT (type a detail) or CHOICE (pick one from {@link #choices}). */
    private String type;
    private Boolean required;
    /** Shown above the follow-up input; the page falls back to a default per type. */
    private String label;
    private String labelEn;
    /** FILE only: 1..MAX_FILES. */
    private Integer maxFiles;
    /** FILE only: IMAGE (jpg/png/webp) or IMAGE_PDF (also pdf). */
    private String accept;
    /** CHOICE only. */
    private List<Choice> choices;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Choice {
        private String value;
        private String valueEn;
    }

    public static final int MAX_FILES = 10;
    private static final Set<String> TYPES = Set.of("FILE", "TEXT", "CHOICE");

    /** The follow-up as it should be stored: null when it asks nothing, settings kept in range. */
    public static OptionFollowUp clean(OptionFollowUp in) {
        if (in == null || in.getType() == null || !TYPES.contains(in.getType())) {
            return null;
        }
        OptionFollowUp out = OptionFollowUp.builder()
                .type(in.getType())
                .required(Boolean.TRUE.equals(in.getRequired()))
                .label(blankToNull(in.getLabel()))
                .labelEn(blankToNull(in.getLabelEn()))
                .build();
        switch (in.getType()) {
            case "FILE" -> {
                int max = in.getMaxFiles() == null ? 1 : in.getMaxFiles();
                out.setMaxFiles(Math.max(1, Math.min(MAX_FILES, max)));
                out.setAccept("IMAGE_PDF".equals(in.getAccept()) ? "IMAGE_PDF" : "IMAGE");
            }
            case "CHOICE" -> {
                List<Choice> choices = in.getChoices() == null ? List.of() : in.getChoices().stream()
                        .filter(Objects::nonNull)
                        .filter(c -> c.getValue() != null && !c.getValue().isBlank())
                        .map(c -> new Choice(c.getValue().trim(), blankToNull(c.getValueEn())))
                        .toList();
                if (choices.isEmpty()) {
                    return null;
                }
                out.setChoices(choices);
            }
            default -> { }
        }
        return out;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
