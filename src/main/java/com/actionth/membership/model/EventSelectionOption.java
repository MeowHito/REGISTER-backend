package com.actionth.membership.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import lombok.AllArgsConstructor;

import javax.persistence.*;

import com.actionth.membership.converter.OptionFollowUpConverter;
import com.actionth.membership.model.dto.OptionFollowUp;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
@Table(name = "eventSelectionOption")
@JsonIgnoreProperties(value = { "hibernateLazyInitializer", "handler" }, ignoreUnknown = true)
@EqualsAndHashCode(callSuper = true)
public class EventSelectionOption extends StandardFields {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "selectionFieldId")
    private EventSelectionField selectionField;

    private String value;

    private String valueEn;

    private String inputType;

    private int position;

    /** What the runner is asked next when they pick this answer; null = nothing. */
    @Convert(converter = OptionFollowUpConverter.class)
    @Column(columnDefinition = "TEXT")
    private OptionFollowUp followUp;
}