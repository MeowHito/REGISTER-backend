package com.actionth.membership.converter;

import com.actionth.membership.model.dto.OptionFollowUp;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.persistence.AttributeConverter;

/** {@link OptionFollowUp} ⇄ JSON text in {@code eventSelectionOption.followUp}. */
public class OptionFollowUpConverter implements AttributeConverter<OptionFollowUp, String> {

    private final ObjectMapper mapper = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Override
    public String convertToDatabaseColumn(OptionFollowUp attribute) {
        if (attribute == null) {
            return null;
        }
        try {
            return mapper.writeValueAsString(attribute);
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not convert option follow-up to JSON", e);
        }
    }

    @Override
    public OptionFollowUp convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return null;
        }
        try {
            return mapper.readValue(dbData, OptionFollowUp.class);
        } catch (Exception e) {
            return null;
        }
    }
}
