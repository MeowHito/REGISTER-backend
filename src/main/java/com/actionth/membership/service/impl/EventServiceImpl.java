package com.actionth.membership.service.impl;

import com.actionth.membership.utils.AgeGroupUtils;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.Authentication;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.HashSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.persistence.EntityManager;
import javax.persistence.EntityNotFoundException;
import javax.persistence.PersistenceContext;
import javax.persistence.Tuple;
import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Root;
import javax.persistence.criteria.Join;
import javax.persistence.criteria.JoinType;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Subquery;
import javax.transaction.Transactional;

import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import com.actionth.membership.exception.EventModificationException;
import com.actionth.membership.exception.ResourceNotFoundException;
import com.actionth.membership.model.AgeGroup;
import com.actionth.membership.model.CountryState;
import com.actionth.membership.model.Event;
import com.actionth.membership.model.EventCalendar;
import com.actionth.membership.model.EventCondition;
import com.actionth.membership.model.EventDetail;
import com.actionth.membership.model.EventPermission;
import com.actionth.membership.model.EventSelectionField;
import com.actionth.membership.model.EventSelectionOption;
import com.actionth.membership.model.EventType;
import com.actionth.membership.model.PagingData;
import com.actionth.membership.model.PaymentType;
import com.actionth.membership.model.Pricing;
import com.actionth.membership.model.ShirtSize;
import com.actionth.membership.model.EventAddOn;
import com.actionth.membership.model.ShirtType;
import com.actionth.membership.model.EventQuestionSection;
import com.actionth.membership.model.dto.EventQuestionSectionDto;
import com.actionth.membership.model.dto.OptionFollowUp;
import com.actionth.membership.repository.OrderDetailShirtRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.actionth.membership.model.StandardFields;
import com.actionth.membership.model.User;
import com.actionth.membership.model.dto.AgeGroupDto;
import com.actionth.membership.model.dto.CountryStateDto;
import com.actionth.membership.model.dto.EventConditionDto;
import com.actionth.membership.model.dto.EventDetailDto;
import com.actionth.membership.model.dto.EventDto;
import com.actionth.membership.model.dto.EventPermissionSummaryDto;
import com.actionth.membership.model.dto.EventSelectionFieldDto;
import com.actionth.membership.model.dto.EventSummaryDto;
import com.actionth.membership.model.dto.EventSelectionOptionDto;
import com.actionth.membership.model.dto.EventTypeAvailabilityResponse;
import com.actionth.membership.model.dto.EventTypeDto;
import com.actionth.membership.model.dto.EventViewDto;
import com.actionth.membership.model.dto.PaymentTypeDto;
import com.actionth.membership.model.dto.PricingDto;
import com.actionth.membership.model.dto.ShirtSizeDto;
import com.actionth.membership.model.dto.EventAddOnDto;
import com.actionth.membership.model.dto.ShirtTypeDto;
import com.actionth.membership.model.projection.EventOrganizerProjection;
import com.actionth.membership.projection.PricingAvailabilityProjection;
import com.actionth.membership.model.request.GeneralRequest;
import com.actionth.membership.repository.EventCalendarRepository;
import com.actionth.membership.repository.EventRepository;
import com.actionth.membership.repository.OrderDetailRepository;
import com.actionth.membership.repository.PricingRepository;
import com.actionth.membership.repository.OrderAddOnRepository;
import com.actionth.membership.repository.UserRepository;
import com.actionth.membership.service.EventAccessService;
import com.actionth.membership.service.EventService;
import com.actionth.membership.utils.ContextUtils;
import com.actionth.membership.utils.SearchPredicateBuilder;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class EventServiceImpl implements EventService {

	private final EventRepository eventRepository;
	private final EventAccessService eventAccessService;
	private final EventCalendarRepository eventCalendarRepository;
	private final UserRepository userRepository;
	private final OrderDetailRepository orderDetailRepository;
	private final OrderAddOnRepository orderAddOnRepository;
	private final OrderDetailShirtRepository orderDetailShirtRepository;
	private final ObjectMapper objectMapper;
	private final PricingRepository pricingRepository;
	private final ModelMapper modelMapper;
	private final ContextUtils contextUtils;

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	public EventDto getEventByUuid(String uuid) {
		Event event = eventRepository.findByUuid(uuid)
				.orElseThrow(() -> new EntityNotFoundException("Event not found with uuid: " + uuid));

		return mapEventToDto(event);
	}

	@Override
	public EventDto getEventByLinkOrUuid(String uuid) {
		Event event = eventRepository.findByLinkOrUuid(uuid)
				.orElseThrow(() -> new EntityNotFoundException("Event not found with uuid: " + uuid));

		return mapEventToDto(event);
	}

	@Override
	public Page<EventViewDto> findAll(GeneralRequest generalRequest) {
		PagingData paging = generalRequest.getPaging();
		Integer createdBy = generalRequest.getCreatedBy() != null
				? generalRequest.getCreatedBy()
				: null;

		Specification<Event> searchSpec = buildSearchSpec(generalRequest);

		if (paging == null || paging.getPage() < 1) {
			List<EventViewDto> dtos = eventRepository.findAll(
					searchSpec,
					Sort.by(Sort.Direction.DESC, "id")).stream()
					.map(event -> mapViewEventToDto(event, createdBy))
					.toList();
			return new PageImpl<>(dtos);
		} else {
			Pageable pageable = PageRequest.of(
					paging.getPage(),
					paging.getSize(),
					paging.getSortField() != null
							? Sort.by(Sort.Direction.fromString(paging.getSortDirection()), paging.getSortField())
							: Sort.by(Sort.Direction.DESC, "id"));

			return eventRepository.findAll(searchSpec, pageable)
					.map(event -> mapViewEventToDto(event, createdBy));
		}
	}

	private Specification<Event> buildSearchSpec(GeneralRequest generalRequest) {
		PagingData paging = generalRequest.getPaging();
		return (root, query, cb) -> {
			query.distinct(true);
			List<Predicate> predicates = new ArrayList<>();

			if (generalRequest.getActive() != null) {
				predicates.add(cb.equal(root.get("active"), generalRequest.getActive()));
			}
			if (generalRequest.getCreatedBy() != null) {
				// Same rule as EventAccessService READ: the event's organizer, or an
				// active collaborator row that grants read.
				Integer userId = generalRequest.getCreatedBy();
				Predicate isOwner = cb.equal(root.get("organizer").get("id"), userId);
				Subquery<Integer> sq = query.subquery(Integer.class);
				Root<EventPermission> ep = sq.from(EventPermission.class);
				sq.select(cb.literal(1));
				sq.where(
						cb.equal(ep.get("event"), root),
						cb.equal(ep.get("user").get("id"), userId),
						cb.isTrue(ep.get("canRead")),
						cb.isTrue(ep.get("active")));
				predicates.add(cb.or(isOwner, cb.exists(sq)));
			}

			predicates.addAll(SearchPredicateBuilder.build(cb, root, paging, s -> {
				if ("province".equalsIgnoreCase(s.getSearchField())) {
					Join<Event, CountryState> countryState = root.join("province", JoinType.LEFT);
					return cb.equal(countryState.get("uuid"), s.getSearchText());
				}
				if ("registrationStatus".equalsIgnoreCase(s.getSearchField())) {
					// "open" = published and now inside the registration window (a missing bound means unbounded),
					// the same rule getEventTypesAvailability applies; "closed" is everything else.
					OffsetDateTime now = OffsetDateTime.now();
					Predicate open = cb.and(
							cb.or(cb.isNull(root.get("isDraft")), cb.isFalse(root.get("isDraft"))),
							cb.or(cb.isNull(root.get("startRegistrationDate")),
									cb.lessThanOrEqualTo(root.get("startRegistrationDate"), now)),
							cb.or(cb.isNull(root.get("endRegistrationDate")),
									cb.greaterThanOrEqualTo(root.get("endRegistrationDate"), now)));
					return "closed".equalsIgnoreCase(s.getSearchText()) ? cb.not(open) : open;
				}
				return null;
			}));

			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	/**
	 * Stat-card counts over exactly the events the list would show the caller.
	 * Selects only a few columns so the whole aggregate is not loaded per event.
	 */
	@Override
	public EventSummaryDto summarize(GeneralRequest generalRequest) {
		CriteriaBuilder cb = entityManager.getCriteriaBuilder();
		CriteriaQuery<Tuple> cq = cb.createTupleQuery();
		Root<Event> root = cq.from(Event.class);
		Predicate where = buildSearchSpec(generalRequest).toPredicate(root, cq, cb);
		Join<Event, CountryState> province = root.join("province", JoinType.LEFT);
		cq.multiselect(root.get("id"), root.get("isDraft"), root.get("endRegistrationDate"), province.get("id"));
		if (where != null) {
			cq.where(where);
		}
		cq.distinct(true);

		OffsetDateTime now = OffsetDateTime.now();
		long total = 0;
		long published = 0;
		long closed = 0;
		Set<Object> provinces = new HashSet<>();
		for (Tuple row : entityManager.createQuery(cq).getResultList()) {
			total++;
			if (!Boolean.TRUE.equals(row.get(1))) {
				published++;
			}
			OffsetDateTime end = (OffsetDateTime) row.get(2);
			if (end != null && end.isBefore(now)) {
				closed++;
			}
			if (row.get(3) != null) {
				provinces.add(row.get(3));
			}
		}
		return EventSummaryDto.builder()
				.total(total)
				.published(published)
				.closed(closed)
				.provinces(provinces.size())
				.build();
	}

	@Override
	public List<OffsetDateTime> getAllEventDatesInMonth(OffsetDateTime date) {
		OffsetDateTime startODT = date.with(TemporalAdjusters.firstDayOfMonth())
				.withHour(0).withMinute(0).withSecond(0).withNano(0);
		OffsetDateTime endODT = date.with(TemporalAdjusters.lastDayOfMonth())
				.withHour(23).withMinute(59).withSecond(59).withNano(999999999);

		List<OffsetDateTime> internalDates = eventCalendarRepository
				.findByActiveTrueAndIsApprovedTrueAndEventDateBetween(startODT, endODT)
				.stream()
				.map(EventCalendar::getEventDate)
				.toList();

		List<OffsetDateTime> externalDates = eventRepository
				.findByActiveTrueAndIsDraftFalseAndEventDateBetween(startODT, endODT)
				.stream()
				.map(Event::getEventDate)
				.toList();

		return Stream.concat(internalDates.stream(), externalDates.stream())
				.distinct()
				.sorted()
				.toList();
	}

	@Override
	public EventDto createEvent(EventDto dto) {
		// Only an admin may create an event on someone else's behalf; an organizer
		// always owns what they create.
		if (!isCurrentUserAdmin()) {
			dto.setOrganizerId(null);
		}
		Event entity = new Event();
		applyDtoToEntity(dto, entity, false);
		entity.setIsDraft(true);
		Event saved = eventRepository.save(entity);
		return mapEventToDto(saved);
	}

	/**
	 * Copies an event's whole configuration (race types, pricing phases, shirts,
	 * conditions, details, questions, add-ons, images) into a new draft. Nothing
	 * that belongs to people is copied: participants, orders, coupons and the
	 * collaborator list stay with the original. The URL slug is unique, so the
	 * copy starts without one.
	 */
	@Override
	public EventDto duplicateEvent(String uuid) {
		Event source = eventRepository.findByUuid(uuid)
				.orElseThrow(() -> new ResourceNotFoundException("Event not found"));
		assertCanModifyEvent(source, false);

		EventDto dto = mapEventToDto(source);
		dto.setId(null);
		dto.setName((source.getName() != null ? source.getName() : "") + " (สำเนา)");
		dto.setLink(null);
		dto.setIsDraft(true);

		// On create every child row is built fresh with a new uuid; the source
		// uuids left on the child DTOs only let pricing find its payment phase.
		Event copy = new Event();
		applyDtoToEntity(dto, copy, false);
		copy.setIsDraft(true);

		// A collaborator who is not the organizer keeps the same access to the
		// copy that they have on the original, or they could not open it.
		Integer userId = contextUtils.getCurrentUserIdOrNull();
		boolean isOrganizer = copy.getOrganizer() != null && Objects.equals(copy.getOrganizer().getId(), userId);
		if (!isCurrentUserAdmin() && !isOrganizer && userId != null) {
			source.getEventPermissions().stream()
					.filter(p -> p.getUser() != null && userId.equals(p.getUser().getId())
							&& !Boolean.FALSE.equals(p.getActive()))
					.findFirst()
					.ifPresent(mine -> {
						EventPermission p = new EventPermission();
						p.setEvent(copy);
						p.setUser(mine.getUser());
						p.setRole(mine.getRole());
						p.syncBooleanFlags();
						copy.getEventPermissions().add(p);
					});
		}

		Event saved = eventRepository.save(copy);
		return mapEventToDto(saved);
	}

	@Override
	public EventDto updateEvent(EventDto dto) {
		Event entity = eventRepository.findByUuid(dto.getId())
				.orElseThrow(() -> new ResourceNotFoundException("Event not found"));
		assertCanModifyEvent(entity, false);

		validateEventModification(entity, dto);

		// Ownership decides who sees the event, so only an admin may hand it to
		// another organizer; a collaborator could otherwise take it over.
		User previousOrganizer = entity.getOrganizer();
		if (!isCurrentUserAdmin()) {
			dto.setOrganizerId(previousOrganizer != null ? previousOrganizer.getUuid() : null);
		}

		applyDtoToEntity(dto, entity, true);
		moveOwnerPermission(entity, previousOrganizer);
		Event updated = eventRepository.save(entity);
		return mapEventToDto(updated);
	}

	private void validateEventModification(Event entity, EventDto dto) {
		boolean hasParticipants = orderDetailRepository.existsByEventIdAndActiveOrder(entity.getId());
		if (!hasParticipants) {
			return;
		}

		Map<String, EventType> existingEventTypes = entity.getEventTypes().stream()
				.filter(et -> et.getUuid() != null)
				.collect(Collectors.toMap(EventType::getUuid, et -> et));

		for (EventTypeDto etDto : dto.getEventTypes()) {
			if (etDto.getId() != null && existingEventTypes.containsKey(etDto.getId())) {
				EventType existingEt = existingEventTypes.get(etDto.getId());
				Long participantCount = orderDetailRepository.countRegisteredByEventTypeId(existingEt.getId());
				
				if (participantCount > 0) {
					if (existingEt.getPrice() != null && etDto.getPrice() != null 
							&& existingEt.getPrice().compareTo(etDto.getPrice()) != 0) {
						throw new EventModificationException(
								"ไม่สามารถแก้ไขราคาได้ เนื่องจากมีผู้สมัครรายการนี้แล้ว",
								"eventType.price",
								existingEt.getName());
					}

					if (etDto.getQuota() != null && etDto.getQuota() < participantCount) {
						throw new EventModificationException(
								"ไม่สามารถลดโควต้าต่ำกว่าจำนวนผู้สมัครได้ (ผู้สมัครปัจจุบัน: " + participantCount + ")",
								"eventType.quota",
								existingEt.getName());
					}
				}

				validatePricingModification(existingEt, etDto);
			}
		}

		List<String> dtoEventTypeIds = dto.getEventTypes().stream()
				.map(EventTypeDto::getId)
				.filter(Objects::nonNull)
				.toList();

		for (EventType existingEt : entity.getEventTypes()) {
			if (existingEt.getUuid() != null && !dtoEventTypeIds.contains(existingEt.getUuid())) {
				Long participantCount = orderDetailRepository.countRegisteredByEventTypeId(existingEt.getId());
				if (participantCount > 0) {
					throw new EventModificationException(
							"ไม่สามารถลบประเภทการแข่งขันได้ เนื่องจากมีผู้สมัครรายการนี้แล้ว",
							"eventType",
							existingEt.getName());
				}
			}
		}

		validateAddOnModification(entity, dto);

		List<String> dtoShirtTypeIds = dto.getShirtTypes().stream()
				.map(ShirtTypeDto::getId)
				.filter(Objects::nonNull)
				.toList();

		for (ShirtType existingSt : entity.getShirtTypes()) {
			if (existingSt.getUuid() != null && !dtoShirtTypeIds.contains(existingSt.getUuid())) {
				boolean hasSelection = orderDetailRepository.existsByShirtTypeIdAndActiveOrder(existingSt.getId())
						|| orderDetailShirtRepository.existsByShirtTypeIdAndActiveOrder(existingSt.getId());
				if (hasSelection) {
					throw new EventModificationException(
							"ไม่สามารถลบประเภทเสื้อได้ เนื่องจากมีผู้สมัครเลือกประเภทนี้แล้ว",
							"shirtType",
							existingSt.getName());
				}
			}

			if (existingSt.getUuid() != null && dtoShirtTypeIds.contains(existingSt.getUuid())) {
				ShirtTypeDto matchingDto = dto.getShirtTypes().stream()
						.filter(st -> existingSt.getUuid().equals(st.getId()))
						.findFirst()
						.orElse(null);

				if (matchingDto != null) {
					List<String> dtoShirtSizeIds = matchingDto.getShirtSizes().stream()
							.map(ShirtSizeDto::getId)
							.filter(Objects::nonNull)
							.toList();

					for (ShirtSize existingSz : existingSt.getShirtSizes()) {
						if (existingSz.getUuid() != null && !dtoShirtSizeIds.contains(existingSz.getUuid())) {
							boolean hasSelection = orderDetailRepository.existsByShirtSizeIdAndActiveOrder(existingSz.getId())
									|| orderDetailShirtRepository.existsByShirtSizeIdAndActiveOrder(existingSz.getId());
							if (hasSelection) {
								throw new EventModificationException(
										"ไม่สามารถลบไซส์เสื้อได้ เนื่องจากมีผู้สมัครเลือกไซส์นี้แล้ว",
										"shirtSize",
										existingSz.getName());
							}
						}
					}
				}
			}
		}
	}

	private void validateAddOnModification(Event entity, EventDto dto) {
		List<EventAddOnDto> dtoAddOns = dto.getAddOns() != null ? dto.getAddOns() : List.of();
		List<String> dtoAddOnIds = dtoAddOns.stream()
				.map(EventAddOnDto::getId)
				.filter(Objects::nonNull)
				.toList();

		for (EventAddOn existing : entity.getAddOns()) {
			if (existing.getUuid() == null) {
				continue;
			}

			boolean sold = orderAddOnRepository.existsByAddOnIdAndActiveOrder(existing.getId());
			if (!sold) {
				continue;
			}

			if (!dtoAddOnIds.contains(existing.getUuid())) {
				throw new EventModificationException(
						"ไม่สามารถลบแพ็กเกจเสริมได้ เนื่องจากมีผู้สมัครซื้อไปแล้ว",
						"addOn",
						existing.getName());
			}

			EventAddOnDto matching = dtoAddOns.stream()
					.filter(a -> existing.getUuid().equals(a.getId()))
					.findFirst()
					.orElse(null);
			if (matching == null) {
				continue;
			}

			if (existing.getPrice() != null && matching.getPrice() != null
					&& existing.getPrice().compareTo(matching.getPrice()) != 0) {
				throw new EventModificationException(
						"ไม่สามารถแก้ไขราคาแพ็กเกจเสริมได้ เนื่องจากมีผู้สมัครซื้อไปแล้ว",
						"addOn.price",
						existing.getName());
			}

			Long used = orderAddOnRepository.sumUsedQtyByAddOnUuid(existing.getUuid());
			if (matching.getQuota() != null && matching.getQuota() < used) {
				throw new EventModificationException(
						"ไม่สามารถลดโควต้าแพ็กเกจเสริมต่ำกว่าจำนวนที่ขายไปแล้วได้ (ขายไปแล้ว: " + used + ")",
						"addOn.quota",
						existing.getName());
			}
		}
	}

	private void validatePricingModification(EventType existingEt, EventTypeDto etDto) {
		Map<String, Pricing> existingPricingMap = existingEt.getPricing().stream()
				.filter(p -> p.getUuid() != null)
				.collect(Collectors.toMap(Pricing::getUuid, p -> p));

		// Check for removed Pricing that has active orders
		List<String> dtoPricingIds = etDto.getPricing().stream()
				.map(PricingDto::getId)
				.filter(Objects::nonNull)
				.toList();

		for (Pricing existingPricing : existingEt.getPricing()) {
			if (existingPricing.getUuid() != null && !dtoPricingIds.contains(existingPricing.getUuid())) {
				boolean hasOrders = orderDetailRepository.existsByPricingIdAndActiveOrder(existingPricing.getId());
				if (hasOrders) {
					String pricingName = existingPricing.getPaymentType() != null 
							? existingPricing.getPaymentType().getName() 
							: "Pricing";
					throw new EventModificationException(
							"ไม่สามารถลบช่วงราคาได้ เนื่องจากมีผู้สมัครใช้ราคานี้แล้ว",
							"pricing",
							pricingName);
				}
			}
		}

		// Check for price/quota modifications on Pricing with active orders
		for (PricingDto pDto : etDto.getPricing()) {
			if (pDto.getId() != null && existingPricingMap.containsKey(pDto.getId())) {
				Pricing existingPricing = existingPricingMap.get(pDto.getId());
				Long usedCount = orderDetailRepository.countByPricingIdAndActiveOrder(existingPricing.getId());

				if (usedCount > 0) {
					String pricingName = existingPricing.getPaymentType() != null 
							? existingPricing.getPaymentType().getName() 
							: "Pricing";

					// Check price change
					if (existingPricing.getPrice() != null && pDto.getPrice() != null
							&& existingPricing.getPrice().compareTo(pDto.getPrice()) != 0) {
						throw new EventModificationException(
								"ไม่สามารถแก้ไขราคาช่วงได้ เนื่องจากมีผู้สมัครใช้ราคานี้แล้ว",
								"pricing.price",
								pricingName);
					}

					// Check quota reduction below used count
					if (pDto.getQuota() != null && pDto.getQuota() < usedCount) {
						throw new EventModificationException(
								"ไม่สามารถลดโควต้าช่วงราคาต่ำกว่าจำนวนผู้สมัครได้ (ผู้สมัครปัจจุบัน: " + usedCount + ")",
								"pricing.quota",
								pricingName);
					}
				}
			}
		}
	}

	@Override
	public void updateStatus(EventDto dto) {
		Event entity = eventRepository.findByUuid(dto.getId())
				.orElseThrow(() -> new ResourceNotFoundException("Event not found"));
		assertCanModifyEvent(entity, false);

		entity.setIsDraft(dto.getIsDraft());
		eventRepository.save(entity);
	}

	@Override
	public void deleteEvent(String uuid, String mode) {
		Event entity = eventRepository.findByUuid(uuid)
				.orElseThrow(() -> new ResourceNotFoundException("Event not found"));
		assertCanModifyEvent(entity, true);

		if ("hard".equals(mode)) {
			eventRepository.delete(entity);
		} else if ("soft".equals(mode)) {
			entity.setActive(false);
			eventRepository.save(entity);
		}
	}

	/**
	 * Mirrors the back-office UI rules (eventList canUpdateRecord / canDelete):
	 * admins may do anything; otherwise update needs ownership or canUpdate on the
	 * caller's EventPermission, and delete needs canDelete.
	 */
	private void assertCanModifyEvent(Event event, boolean deleting) {
		eventAccessService.assertCan(event, deleting ? EventAccessService.Access.DELETE : EventAccessService.Access.UPDATE);
	}

	/**
	 * When an admin hands an event to another organizer, the "owner" collaborator
	 * row follows: the previous organizer loses it and the new one gets it.
	 */
	private void moveOwnerPermission(Event entity, User previousOrganizer) {
		User organizer = entity.getOrganizer();
		if (organizer == null || (previousOrganizer != null
				&& Objects.equals(previousOrganizer.getId(), organizer.getId()))) {
			return;
		}
		if (previousOrganizer != null) {
			entity.getEventPermissions().removeIf(p -> p.getUser() != null
					&& Objects.equals(p.getUser().getId(), previousOrganizer.getId())
					&& "owner".equals(p.getRole()));
		}
		EventPermission owner = entity.getEventPermissions().stream()
				.filter(p -> p.getUser() != null && Objects.equals(p.getUser().getId(), organizer.getId()))
				.findFirst()
				.orElseGet(() -> {
					EventPermission p = new EventPermission();
					p.setEvent(entity);
					p.setUser(organizer);
					entity.getEventPermissions().add(p);
					return p;
				});
		owner.setRole("owner");
		owner.setActive(true);
		owner.syncBooleanFlags();
	}

	private boolean isCurrentUserAdmin() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getAuthorities().stream()
				.anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
	}

	@Override
	public List<EventDto> findEventByOrganizer(String id) {
		List<EventOrganizerProjection> results = eventRepository.findEventByOrganizer(id);
		return results.stream()
				.map(result -> {
					EventDto dto = new EventDto();
					dto.setId(result.getUuid());
					dto.setName(result.getName());
					dto.setEventDate(result.getEventDate());
					return dto;
				})
				.toList();
	}

	@Override
	public List<EventDto> findEventByPermission(String id) {
		List<EventOrganizerProjection> results = eventRepository.findEventByPermission(id);
		return results.stream()
				.map(result -> {
					EventDto dto = new EventDto();
					dto.setId(result.getUuid());
					dto.setName(result.getName());
					dto.setEventDate(result.getEventDate());
					return dto;
				})
				.toList();
	}

	@Override
	public Map<String, Object> findIdAndNameByUuid(String id) {
		return eventRepository.findIdAndNameByUuid(id);
	}

	private void applyDtoToEntity(EventDto dto, Event entity, boolean isUpdate) {
		entity.setName(dto.getName());
		entity.setEventDate(dto.getEventDate());
		entity.setOrganizerName(dto.getOrganizerName());
		entity.setLocation(dto.getLocation());
		entity.setDescription(dto.getDescription());
		entity.setLogoUrl(dto.getLogoUrl());
		entity.setPictureUrl(dto.getPictureUrl());
		entity.setPrefixPath(dto.getPrefixPath());
		entity.setType(dto.getType());
		entity.setLink(dto.getLink());
		entity.setStartRegistrationDate(dto.getStartRegistrationDate());
		entity.setEndRegistrationDate(dto.getEndRegistrationDate());
		entity.setShippingFee(dto.getShippingFee());
		entity.setGeneralInfoTitle(dto.getGeneralInfoTitle());
		entity.setEventTypeTitle(dto.getEventTypeTitle());
		entity.setEventPrimaryColor(dto.getEventPrimaryColor());
		entity.setEventSecondaryColor(dto.getEventSecondaryColor());
		entity.setEventFontColor(dto.getEventFontColor());
		entity.setIsDraft(dto.getIsDraft());
		entity.setShowChecklist(dto.getShowChecklist());
		// Test mode waives payment, so only an admin may flip it; anyone else
		// saving the event keeps whatever the admin last set.
		if (isCurrentUserAdmin()) {
			entity.setTestMode(Boolean.TRUE.equals(dto.getTestMode()));
		} else if (!isUpdate) {
			entity.setTestMode(false);
		}
		entity.setFieldConfig(writeFieldConfig(dto.getFieldConfig()));
		entity.setPdpaConsentEnabled(Boolean.TRUE.equals(dto.getPdpaConsentEnabled()));
		entity.setAgeCalcMethod(AgeGroupUtils.normalizeAgeCalcMethod(dto.getAgeCalcMethod()));

		if (dto.getProvinceId() != null) {
			CountryState countryState = eventRepository.findCountryStateByUuid(dto.getProvinceId())
					.orElseThrow(() -> new ResourceNotFoundException(
							"Province not found: " + dto.getProvinceId()));
			entity.setProvince(countryState);
		} else {
			entity.setProvince(null);
		}

		// Organizer (nullable). On update a missing organizerId keeps the owner.
		if (dto.getOrganizerId() != null) {
			User organizer = userRepository.findByUuid(dto.getOrganizerId())
					.orElseThrow(() -> new ResourceNotFoundException(
							"Organizer not found: " + dto.getOrganizerId()));
			entity.setOrganizer(organizer);
		} else if (isUpdate && entity.getOrganizer() != null) {
			// keep the current organizer
		} else if (contextUtils.getCurrentUserIdOrNull() != null) {
			User organizer = userRepository.findById(contextUtils.getCurrentUserIdOrNull())
					.orElseThrow(() -> new ResourceNotFoundException(
							"Organizer not found: " + dto.getOrganizerId()));
			entity.setOrganizer(organizer);
		} else {
			entity.setOrganizer(null);
		}

		// === EventConditions ===
		mergeChild(entity.getEventConditions(), dto.getEventConditions(), (dtoC, existingMap) -> {
			EventCondition c = existingMap.getOrDefault(dtoC.getId(), new EventCondition());
			c.setDescription(dtoC.getDescription());
			c.setDetail(dtoC.getDetail());
			c.setEvent(entity);
			return c;
		});

		// === EventDetails ===
		mergeChild(entity.getEventDetails(), dto.getEventDetails(), (dtoD, existingMap) -> {
			EventDetail d = existingMap.getOrDefault(dtoD.getId(), new EventDetail());
			d.setTitle(dtoD.getTitle());
			d.setDetail(dtoD.getDetail());
			d.setType(dtoD.getType());
			d.setPosition(dtoD.getPosition());
			d.setEvent(entity);
			return d;
		});

		// === PaymentTypes ===
		Map<String, PaymentType> paymentMap = entity.getPaymentTypes().stream()
				.filter(pt -> pt.getUuid() != null)
				.collect(Collectors.toMap(PaymentType::getUuid, pt -> pt));
		List<PaymentType> newPayments = new ArrayList<>();
		for (PaymentTypeDto pt : dto.getPaymentTypes()) {
			PaymentType p = isUpdate && pt.getId() != null && paymentMap.containsKey(pt.getId())
					? paymentMap.get(pt.getId())
					: new PaymentType();

			p.setTempUuid(pt.getId());
			p.setName(pt.getName());
			p.setEndDate(pt.getEndDate());
			p.setEvent(entity);
			newPayments.add(p);
		}
		entity.getPaymentTypes().clear();
		entity.getPaymentTypes().addAll(newPayments);

		// === ShirtTypes & ShirtSizes ===
		mergeChild(entity.getShirtTypes(), dto.getShirtTypes(), (dtoSt, shirtTypeMap) -> {
			ShirtType st = isUpdate && dtoSt.getId() != null
					&& shirtTypeMap.containsKey(dtoSt.getId())
							? shirtTypeMap.get(dtoSt.getId())
							: new ShirtType();

			st.setName(dtoSt.getName());
			st.setDescription(dtoSt.getDescription());
			st.setCategory(normaliseShirtCategory(dtoSt.getCategory()));
			st.setPosition(dtoSt.getPosition());
			st.setEventTypeIds(dtoSt.getEventTypeIds() == null || dtoSt.getEventTypeIds().isEmpty()
					? null
					: String.join(",", dtoSt.getEventTypeIds()));
			st.setEvent(entity);

			// Sizes keep their uuid (and so their registrants) wherever they are moved to; the
			// position is the order the organizer arranged them in.
			List<ShirtSizeDto> sizeDtos = dtoSt.getShirtSizes() != null ? dtoSt.getShirtSizes() : List.of();
			mergeChild(st.getShirtSizes(), sizeDtos, (dtoSz, szMap) -> {
				ShirtSize sz = isUpdate && dtoSz.getId() != null
						&& szMap.containsKey(dtoSz.getId())
								? szMap.get(dtoSz.getId())
								: new ShirtSize();
				sz.setName(dtoSz.getName());
				sz.setChestSize(dtoSz.getChestSize());
				sz.setLengthSize(dtoSz.getLengthSize());
				sz.setPosition(dtoSz.getPosition() != null ? dtoSz.getPosition() : sizeDtos.indexOf(dtoSz));
				sz.setShirtType(st);
				return sz;
			});

			return st;
		});
		for (int i = 0; i < entity.getShirtTypes().size(); i++) {
			if (entity.getShirtTypes().get(i).getPosition() == null) {
				entity.getShirtTypes().get(i).setPosition(i);
			}
		}

		// === EventTypes ===
		Map<String, EventType> eventTypeMap = entity.getEventTypes().stream()
				.filter(et -> et.getUuid() != null)
				.collect(Collectors.toMap(EventType::getUuid, et -> et));
		List<EventType> newEventTypes = new ArrayList<>();

		for (EventTypeDto et : dto.getEventTypes()) {
			EventType eventType = isUpdate && et.getId() != null && eventTypeMap.containsKey(et.getId())
					? eventTypeMap.get(et.getId())
					: new EventType();

			eventType.setName(et.getName());
			eventType.setEventDate(et.getEventDate());
			eventType.setQuota(et.getQuota());
			eventType.setPrice(et.getPrice());
			eventType.setIsNoShirt(et.getIsNoShirt());
			eventType.setDiscountNoShirt(et.getDiscountNoShirt());
			eventType.setIsTeam(et.getIsTeam());
			if (Boolean.TRUE.equals(et.getIsTeam())) {
				if (et.getTeamSize() == null || et.getTeamSize() < 2) {
					throw new EventModificationException("ประเภทการแข่งขันแบบทีมต้องกำหนดจำนวนสมาชิกต่อทีมอย่างน้อย 2 คน",
							"eventType.teamSize", et.getName());
				}
				eventType.setTeamSize(et.getTeamSize());
				eventType.setTeamPricing("PER_TEAM".equalsIgnoreCase(et.getTeamPricing()) ? "PER_TEAM" : "PER_PERSON");
			} else {
				eventType.setTeamSize(null);
				eventType.setTeamPricing(null);
			}
			eventType.setEvent(entity);

			// === Pricing ===
			mergeChild(eventType.getPricing(), et.getPricing(), (dtoP, existingMap) -> {
				Pricing p = isUpdate && dtoP.getId() != null && existingMap.containsKey(dtoP.getId())
						? existingMap.get(dtoP.getId())
						: new Pricing();

				p.setPrice(dtoP.getPrice());
				p.setQuota(dtoP.getQuota());
				PaymentType matched = newPayments.stream()
						.filter(x -> Objects.equals(x.getTempUuid(), dtoP.getPaymentTypeId()))
						.findFirst()
						.orElseThrow(() -> new RuntimeException(
								"PaymentType not found: " + dtoP.getPaymentTypeId()));
				p.setPaymentType(matched);
				p.setEventType(eventType);
				return p;
			});

			// === AgeGroups ===
			mergeChild(eventType.getAgeGroups(), et.getAgeGroups(), (dtoA, existingMap) -> {
				AgeGroup ag = isUpdate && dtoA.getId() != null && existingMap.containsKey(dtoA.getId())
						? existingMap.get(dtoA.getId())
						: new AgeGroup();

				ag.setGender(AgeGroup.Gender.valueOf(dtoA.getGender().toLowerCase()));
				ag.setMinAge(dtoA.getMinAge());
				ag.setMaxAge(dtoA.getMaxAge());
				ag.setPosition(dtoA.getPosition());
				ag.setEventType(eventType);
				return ag;
			});

			// === EventSelection Field ===
			mergeChild(eventType.getSelectionFields(), et.getSelectionFields(), (dtoF, existingMap) -> {
				EventSelectionField f = isUpdate && dtoF.getId() != null && existingMap.containsKey(dtoF.getId())
						? existingMap.get(dtoF.getId())
						: new EventSelectionField();

				f.setTitle(dtoF.getTitle());
				f.setTitleEn(dtoF.getTitleEn());
				f.setType(dtoF.getType());
				f.setRequired(dtoF.isRequired());
				f.setPosition(dtoF.getPosition());
				f.setEventType(eventType);

				mergeChild(f.getOptions(), dtoF.getOptions(), (dtoO, existingOptMap) -> {
					EventSelectionOption opt = isUpdate && dtoO.getId() != null && existingOptMap.containsKey(dtoO.getId())
							? existingOptMap.get(dtoO.getId())
							: new EventSelectionOption();

					opt.setValue(dtoO.getValue());
					opt.setValueEn(dtoO.getValueEn());
					opt.setInputType(dtoO.getInputType());
					opt.setFollowUp(OptionFollowUp.clean(dtoO.getFollowUp()));
					opt.setPosition(dtoO.getPosition());
					opt.setSelectionField(f);
					return opt;
				});

				return f;
			});

			newEventTypes.add(eventType);
		}

		entity.getEventTypes().clear();
		entity.getEventTypes().addAll(newEventTypes);

		// === Sponsor questionnaire sections (before the fields, which point at them) ===
		Map<String, EventQuestionSection> sectionByDtoId = new HashMap<>();
		List<EventQuestionSectionDto> sectionDtos = dto.getQuestionSections() != null ? dto.getQuestionSections() : List.of();
		mergeChild(entity.getQuestionSections(), sectionDtos, (dtoS, existingMap) -> {
			EventQuestionSection sec = isUpdate && dtoS.getId() != null && existingMap.containsKey(dtoS.getId())
					? existingMap.get(dtoS.getId())
					: new EventQuestionSection();
			sec.setTitle(dtoS.getTitle());
			sec.setTitleEn(dtoS.getTitleEn());
			sec.setDescription(dtoS.getDescription());
			sec.setLogoUrl(dtoS.getLogoUrl());
			sec.setPrefixPath(dtoS.getPrefixPath());
			sec.setPosition(dtoS.getPosition() != null ? dtoS.getPosition() : sectionDtos.indexOf(dtoS));
			if (sec.getShareToken() == null || sec.getShareToken().isBlank()) {
				sec.setShareToken(UUID.randomUUID().toString().replace("-", ""));
			}
			sec.setEvent(entity);
			if (dtoS.getId() != null) {
				sectionByDtoId.put(dtoS.getId(), sec);
			}
			return sec;
		});

		// === EventSelection Field ===
		mergeChild(entity.getSelectionFields(), dto.getSelectionFields(), (dtoF, existingMap) -> {
			EventSelectionField f = isUpdate && dtoF.getId() != null && existingMap.containsKey(dtoF.getId())
					? existingMap.get(dtoF.getId())
					: new EventSelectionField();

			f.setTitle(dtoF.getTitle());
			f.setTitleEn(dtoF.getTitleEn());
			f.setType(dtoF.getType());
			f.setRequired(dtoF.isRequired());
			f.setPosition(dtoF.getPosition());
			f.setSection(dtoF.getSectionId() != null ? sectionByDtoId.get(dtoF.getSectionId()) : null);
			f.setEvent(entity);

			// === Options ===
			mergeChild(f.getOptions(), dtoF.getOptions(), (dtoO, existingOptMap) -> {
				EventSelectionOption opt = isUpdate && dtoO.getId() != null && existingOptMap.containsKey(dtoO.getId())
						? existingOptMap.get(dtoO.getId())
						: new EventSelectionOption();

				opt.setValue(dtoO.getValue());
				opt.setValueEn(dtoO.getValueEn());
				opt.setInputType(dtoO.getInputType());
					opt.setFollowUp(OptionFollowUp.clean(dtoO.getFollowUp()));
				opt.setPosition(dtoO.getPosition());
				opt.setSelectionField(f);

				return opt;
			});

			return f;
		});

		// === Add-ons (optional packages: accommodation, photos, shuttle…) ===
		mergeChild(entity.getAddOns(), dto.getAddOns() != null ? dto.getAddOns() : List.<EventAddOnDto>of(),
				(dtoA, existingMap) -> {
					EventAddOn a = isUpdate && dtoA.getId() != null && existingMap.containsKey(dtoA.getId())
							? existingMap.get(dtoA.getId())
							: new EventAddOn();

					a.setName(dtoA.getName());
					a.setNameEn(dtoA.getNameEn());
					a.setDescription(dtoA.getDescription());
					a.setDescriptionEn(dtoA.getDescriptionEn());
					a.setCategory(dtoA.getCategory());
					a.setImageUrl(dtoA.getImageUrl());
					a.setPrefixPath(dtoA.getPrefixPath());
					a.setPrice(dtoA.getPrice());
					a.setQuota(dtoA.getQuota());
					a.setMaxPerOrder(dtoA.getMaxPerOrder());
					a.setPerApplicant(Boolean.TRUE.equals(dtoA.getPerApplicant()));
					a.setNoteLabel(dtoA.getNoteLabel());
					a.setNoteLabelEn(dtoA.getNoteLabelEn());
					a.setNoteRequired(Boolean.TRUE.equals(dtoA.getNoteRequired()));
					a.setPosition(dtoA.getPosition());
					// null on a freshly added row → on sale by default
					a.setActive(!Boolean.FALSE.equals(dtoA.getActive()));
					a.setEvent(entity);
					return a;
				});

		// === Event Permission (only on create) ===
		if (!isUpdate) {
			entity.getEventPermissions().clear();
			EventPermission e = new EventPermission();
			e.setEvent(entity);
			e.setUser(entity.getOrganizer());
			e.setRole("owner");
			e.syncBooleanFlags();
			entity.getEventPermissions().add(e);
		}
	}

	private EventViewDto mapViewEventToDto(Event event, Integer createdBy) {
		EventViewDto eventMapper = modelMapper.map(event, EventViewDto.class);
		// eventTypes is already loaded eagerly with the event, so this adds no query.
		eventMapper.setDistances(event.getEventTypes() == null ? List.of()
				: event.getEventTypes().stream()
						.filter(et -> !Boolean.FALSE.equals(et.getActive()) && et.getName() != null
								&& !et.getName().isBlank())
						.map(et -> et.getName().trim())
						.distinct()
						.toList());

		ZonedDateTime now = ZonedDateTime.now(ZoneId.of("Asia/Bangkok"));

		ZonedDateTime start = event.getStartRegistrationDate().atZoneSameInstant(ZoneId.of("Asia/Bangkok"));
		ZonedDateTime end = event.getEndRegistrationDate().atZoneSameInstant(ZoneId.of("Asia/Bangkok"));

		if (now.isBefore(start)) {
			eventMapper.setEventStatus("soon");
		} else if (!now.isAfter(end)) {
			eventMapper.setEventStatus("openRegistration");
		} else {
			eventMapper.setEventStatus("closedRegistration");
		}

		String ownerUuid = event.getOrganizer().getUuid();
		eventMapper.setOrganizerId(ownerUuid);
		if (createdBy != null) {
			EventPermission myPermission = event.getEventPermissions().stream()
					.filter(p -> p.getUser() != null && Objects.equals(p.getUser().getId(), createdBy)
							&& !Boolean.FALSE.equals(p.getActive()))
					.findFirst()
					.orElse(null);
			boolean isOwner = Objects.equals(event.getOrganizer().getId(), createdBy);
			if (isOwner) {
				// Mirrors EventAccessService: ownership grants read/update, delete needs the flag.
				eventMapper.setPermission(EventPermissionSummaryDto.builder()
						.role("owner")
						.canRead(true)
						.canUpdate(true)
						.canDelete(myPermission != null && Boolean.TRUE.equals(myPermission.getCanDelete()))
						.build());
			} else if (myPermission != null) {
				String role;
				if (myPermission.getUser().getUuid().equals(ownerUuid)) {
					role = "owner";
				} else if (myPermission.getRole() != null && !myPermission.getRole().isEmpty()) {
					role = myPermission.getRole();
				} else if (Boolean.TRUE.equals(myPermission.getCanUpdate())) {
					role = "editor";
				} else {
					role = "viewer";
				}
				eventMapper.setPermission(EventPermissionSummaryDto.builder()
						.role(role)
						.canRead(Boolean.TRUE.equals(myPermission.getCanRead()))
						.canUpdate(Boolean.TRUE.equals(myPermission.getCanUpdate()))
						.canDelete(Boolean.TRUE.equals(myPermission.getCanDelete()))
						.build());
			}
		} else {
			eventMapper.setPermission(EventPermissionSummaryDto.builder()
					.role("admin")
					.canRead(true)
					.canUpdate(true)
					.canDelete(false)
					.build());
		}

		return eventMapper;
	}

	private EventDto mapEventToDto(Event event) {
		return EventDto.builder()
				.id(event.getUuid())
				.name(event.getName())
				.eventDate(event.getEventDate())
				.organizerName(event.getOrganizerName())
				.organizerId(event.getOrganizer() != null ? event.getOrganizer().getUuid() : null)
				.location(event.getLocation())
				.description(event.getDescription())
				.logoUrl(event.getLogoUrl())
				.pictureUrl(event.getPictureUrl())
				.prefixPath(event.getPrefixPath())
				.province(event.getProvince() != null ? modelMapper.map(event.getProvince(), CountryStateDto.class): null)
				.provinceId(event.getProvince() != null ? event.getProvince().getUuid() : null)
				.type(event.getType())
				.link(event.getLink())
				.startRegistrationDate(event.getStartRegistrationDate())
				.endRegistrationDate(event.getEndRegistrationDate())
				.shippingFee(event.getShippingFee())
				.generalInfoTitle(event.getGeneralInfoTitle())
				.eventTypeTitle(event.getEventTypeTitle())
				.eventPrimaryColor(event.getEventPrimaryColor())
				.eventSecondaryColor(event.getEventSecondaryColor())
				.eventFontColor(event.getEventFontColor())
				.isDraft(event.getIsDraft())
				.showChecklist(event.getShowChecklist())
				.testMode(Boolean.TRUE.equals(event.getTestMode()))
				.pdpaConsentEnabled(Boolean.TRUE.equals(event.getPdpaConsentEnabled()))
				.ageCalcMethod(event.getAgeCalcMethod())
				.fieldConfig(readFieldConfig(event.getFieldConfig()))
				.questionSections(mapQuestionSections(event))
				.eventConditions(event.getEventConditions().stream()
						.map(ec -> EventConditionDto.builder()
								.id(ec.getUuid())
								.description(ec.getDescription())
								.detail(ec.getDetail())
								.build())
						.toList())

				.eventDetails(event.getEventDetails().stream().map(ed -> EventDetailDto.builder()
						.id(ed.getUuid())
						.title(ed.getTitle())
						.detail(ed.getDetail())
						.type(ed.getType())
						.position(ed.getPosition())
						.build()).toList())

				.selectionFields(event.getSelectionFields().stream()
						.sorted(Comparator.comparing(f -> f.getPosition() != null ? f.getPosition() : Integer.MAX_VALUE))
						.map(field -> EventSelectionFieldDto.builder()
								.id(field.getUuid())
								.title(field.getTitle())
								.titleEn(field.getTitleEn())
								.type(field.getType())
								.required(field.isRequired())
								.sectionId(field.getSection() != null ? field.getSection().getUuid() : null)
								.position(field.getPosition())
								.options(field.getOptions().stream()
										.map(opt -> EventSelectionOptionDto.builder()
												.id(opt.getUuid())
												.value(opt.getValue())
												.valueEn(opt.getValueEn())
												.inputType(opt.getInputType())
												.followUp(opt.getFollowUp())
												.position(opt.getPosition())
												.build())
										.toList())
								.build())
						.toList())

				.paymentTypes(event.getPaymentTypes().stream().map(pt -> PaymentTypeDto.builder()
						.id(pt.getUuid())
						.name(pt.getName())
						.endDate(pt.getEndDate())
						.build()).toList())

				.eventTypes(event.getEventTypes().stream().map(et -> EventTypeDto.builder()
						.id(et.getUuid())
						.name(et.getName())
						.eventDate(et.getEventDate())
						.quota(et.getQuota())
						.price(et.getPrice())
						.isNoShirt(et.getIsNoShirt())
						.discountNoShirt(et.getDiscountNoShirt())
						.isTeam(et.getIsTeam())
						.teamSize(et.getTeamSize())
						.teamPricing(et.getTeamPricing())

						.pricing(mapPricingWithCalculatedStartDate(et))

						.isQuotaFull(computeEventTypeQuotaFull(et))

						.ageGroups(et.getAgeGroups().stream().map(ag -> AgeGroupDto.builder()
								.id(ag.getUuid())
								.gender(ag.getGender().name())
								.minAge(ag.getMinAge())
								.maxAge(ag.getMaxAge())
								.position(ag.getPosition())
								.build()).toList())

						.selectionFields(et.getSelectionFields().stream()
								.sorted(Comparator.comparing(f -> f.getPosition() != null ? f.getPosition() : Integer.MAX_VALUE))
								.map(f -> EventSelectionFieldDto.builder()
								.id(f.getUuid())
								.title(f.getTitle())
								.titleEn(f.getTitleEn())
								.type(f.getType())
								.required(f.isRequired())
								.position(f.getPosition())
								.options(f.getOptions().stream().map(o -> EventSelectionOptionDto.builder()
										.id(o.getUuid())
										.value(o.getValue())
										.valueEn(o.getValueEn())
										.inputType(o.getInputType())
										.followUp(o.getFollowUp())
										.position(o.getPosition())
										.build()).toList())
								.build()).toList())
						.build()).toList())
				.addOns(mapAddOns(event))
				.shirtTypes(mapShirtTypes(event))
				.build();
	}

	private static final List<String> SHIRT_CATEGORY_ORDER = List.of("RACE", "FINISHER", "SPECIAL");

	static String normaliseShirtCategory(String category) {
		String c = category != null ? category.trim().toUpperCase() : "";
		return SHIRT_CATEGORY_ORDER.contains(c) ? c : "RACE";
	}

	private static int pos(Integer position) {
		return position != null ? position : Integer.MAX_VALUE;
	}

	/**
	 * Styles grouped by category (race, finisher, special) in the organizer's order, sizes in
	 * their arranged order, each size carrying how many runners already hold it so the back
	 * office can warn before a rename.
	 */
	private List<ShirtTypeDto> mapShirtTypes(Event event) {
		Map<String, Long> used = new HashMap<>();
		if (event.getId() != null) {
			for (Object[] row : orderDetailRepository.countBySizeForEvent(event.getId())) {
				used.merge((String) row[0], ((Number) row[1]).longValue(), Long::sum);
			}
			for (Object[] row : orderDetailShirtRepository.countBySizeForEvent(event.getId())) {
				used.merge((String) row[0], ((Number) row[1]).longValue(), Long::sum);
			}
		}
		return event.getShirtTypes().stream()
				.sorted(Comparator.<ShirtType>comparingInt(st -> SHIRT_CATEGORY_ORDER.indexOf(normaliseShirtCategory(st.getCategory())))
						.thenComparingInt(st -> pos(st.getPosition())))
				.map(st -> ShirtTypeDto.builder()
						.id(st.getUuid())
						.name(st.getName())
						.description(st.getDescription())
						.category(normaliseShirtCategory(st.getCategory()))
						.position(st.getPosition())
						.eventTypeIds(st.getEventTypeIds() == null || st.getEventTypeIds().isBlank()
								? List.of()
								: Stream.of(st.getEventTypeIds().split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList())
						.shirtSizes(st.getShirtSizes().stream()
								.sorted(Comparator.comparingInt(sz -> pos(sz.getPosition())))
								.map(sz -> ShirtSizeDto.builder()
										.id(sz.getUuid())
										.name(sz.getName())
										.chestSize(sz.getChestSize())
										.lengthSize(sz.getLengthSize())
										.position(sz.getPosition())
										.usedCount(used.getOrDefault(sz.getUuid(), 0L))
										.build())
								.toList())
						.build())
				.toList();
	}

	/** The sponsor share token is only handed to people who may edit the event. */
	private List<EventQuestionSectionDto> mapQuestionSections(Event event) {
		boolean canEdit = canEditEvent(event);
		return event.getQuestionSections().stream()
				.sorted(Comparator.comparingInt(sec -> pos(sec.getPosition())))
				.map(sec -> EventQuestionSectionDto.builder()
						.id(sec.getUuid())
						.title(sec.getTitle())
						.titleEn(sec.getTitleEn())
						.description(sec.getDescription())
						.logoUrl(sec.getLogoUrl())
						.prefixPath(sec.getPrefixPath())
						.position(sec.getPosition())
						.shareToken(canEdit ? sec.getShareToken() : null)
						.build())
				.toList();
	}

	private boolean canEditEvent(Event event) {
		if (isCurrentUserAdmin()) {
			return true;
		}
		Integer userId = contextUtils.getCurrentUserIdOrNull();
		if (userId == null) {
			return false;
		}
		if (event.getOrganizer() != null && userId.equals(event.getOrganizer().getId())) {
			return true;
		}
		return event.getEventPermissions().stream()
				.anyMatch(p -> p.getUser() != null && userId.equals(p.getUser().getId())
						&& !Boolean.FALSE.equals(p.getActive()) && Boolean.TRUE.equals(p.getCanUpdate()));
	}

	private String writeFieldConfig(Map<String, String> config) {
		if (config == null || config.isEmpty()) {
			return null;
		}
		try {
			Map<String, String> clean = new LinkedHashMap<>();
			config.forEach((k, v) -> {
				if (k != null && v != null && !v.isBlank()) {
					clean.put(k, v.trim().toUpperCase());
				}
			});
			return clean.isEmpty() ? null : objectMapper.writeValueAsString(clean);
		} catch (Exception e) {
			throw new IllegalArgumentException("fieldConfig ไม่ถูกต้อง", e);
		}
	}

	private Map<String, String> readFieldConfig(String json) {
		if (json == null || json.isBlank()) {
			return Map.of();
		}
		try {
			return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {
			});
		} catch (Exception e) {
			return Map.of();
		}
	}

	/**
	 * Add-ons with their live remaining stock. The used-quantity totals are read
	 * once per event rather than per add-on so the registration page costs a
	 * single extra query no matter how many packages an organizer offers.
	 */
	private List<EventAddOnDto> mapAddOns(Event event) {
		List<EventAddOn> addOns = event.getAddOns();
		if (addOns == null || addOns.isEmpty()) {
			return List.of();
		}

		Map<String, Long> usedByUuid = new java.util.HashMap<>();
		for (Object[] row : orderAddOnRepository.sumUsedQtyByEventId(event.getId())) {
			usedByUuid.put((String) row[0], ((Number) row[1]).longValue());
		}

		return addOns.stream()
				.sorted(Comparator.comparing(a -> a.getPosition() != null ? a.getPosition() : 0))
				.map(a -> {
					int used = usedByUuid.getOrDefault(a.getUuid(), 0L).intValue();
					Integer available = a.getQuota() != null ? Math.max(a.getQuota() - used, 0) : null;
					return EventAddOnDto.builder()
							.id(a.getUuid())
							.name(a.getName())
							.nameEn(a.getNameEn())
							.description(a.getDescription())
							.descriptionEn(a.getDescriptionEn())
							.category(a.getCategory())
							.imageUrl(a.getImageUrl())
							.prefixPath(a.getPrefixPath())
							.price(a.getPrice())
							.quota(a.getQuota())
							.maxPerOrder(a.getMaxPerOrder())
							.perApplicant(Boolean.TRUE.equals(a.getPerApplicant()))
							.noteLabel(a.getNoteLabel())
							.noteLabelEn(a.getNoteLabelEn())
							.noteRequired(Boolean.TRUE.equals(a.getNoteRequired()))
							.position(a.getPosition())
							.active(!Boolean.FALSE.equals(a.getActive()))
							.usedQuota(used)
							.availableQuota(available)
							.isSoldOut(available != null && available <= 0)
							.build();
				})
				.toList();
	}

	private List<PricingDto> mapPricingWithCalculatedStartDate(EventType eventType) {
		List<Pricing> pricingList = eventType.getPricing();
		OffsetDateTime startDate = eventType.getEvent() != null ? eventType.getEvent().getStartRegistrationDate() : null;

		if (pricingList == null || pricingList.isEmpty())
			return List.of();

		List<Pricing> sortedList = pricingList.stream()
				.sorted(Comparator.comparing(p -> Optional.ofNullable(p.getPaymentType())
						.map(PaymentType::getEndDate)
						.orElse(OffsetDateTime.MIN)))
				.toList();

		Map<String, Long> usedQuotaMap = new java.util.HashMap<>();
		List<PricingAvailabilityProjection> allPricings = pricingRepository.findAllPricingsWithQuota(eventType.getId());
		for (PricingAvailabilityProjection p : allPricings) {
			usedQuotaMap.put(p.getPricingUuid(), p.getUsedQuota());
		}

		List<PricingDto> result = new ArrayList<>();
		OffsetDateTime prevEndDate = null;

		for (Pricing pricing : sortedList) {
			OffsetDateTime endDate = Optional.ofNullable(pricing.getPaymentType())
					.map(PaymentType::getEndDate)
					.orElse(null);

			Long usedCount = usedQuotaMap.getOrDefault(pricing.getUuid(), 0L);
			boolean isFull = pricing.getQuota() != null && usedCount >= pricing.getQuota();

			PricingDto dto = PricingDto.builder()
					.id(pricing.getUuid())
					.price(pricing.getPrice())
					.quota(pricing.getQuota())
					.paymentTypeId(Optional.ofNullable(pricing.getPaymentType()).map(PaymentType::getUuid).orElse(null))
					.paymentName(Optional.ofNullable(pricing.getPaymentType()).map(PaymentType::getName).orElse(null))
					.startDate(prevEndDate != null ? prevEndDate.plusDays(1) : startDate)
					.endDate(endDate)
					.isQuotaFull(isFull)
					.build();

			result.add(dto);
			prevEndDate = endDate;
		}

		return result;
	}

	private Boolean computeEventTypeQuotaFull(EventType eventType) {
		Integer quota = eventType.getQuota();
		if (quota == null) return false;
		Long registeredCount = orderDetailRepository.countRegisteredByEventTypeId(eventType.getId());
		return registeredCount >= quota;
	}

	private <T, D> void mergeChild(List<T> entityList, List<D> dtoList, BiFunction<D, Map<String, T>, T> mapFunc) {
		Map<String, T> existingMap = entityList.stream()
				.filter(e -> e instanceof StandardFields standardFields && standardFields.getUuid() != null)
				.collect(Collectors.toMap(e -> ((StandardFields) e).getUuid(), e -> e));

		List<T> result = dtoList.stream()
				.map(dto -> mapFunc.apply(dto, existingMap))
				.toList();

		entityList.clear();
		entityList.addAll(result);
	}

	@Override
	public List<EventTypeAvailabilityResponse> getEventTypesAvailability(String eventId) {
		Event event = eventRepository.findByLinkOrUuid(eventId)
				.orElseThrow(() -> new ResourceNotFoundException("Event not found"));

		OffsetDateTime now = OffsetDateTime.now();
		OffsetDateTime startDate = event.getStartRegistrationDate();
		OffsetDateTime endDate = event.getEndRegistrationDate();

		if (startDate != null && now.isBefore(startDate)) {
			throw new ResourceNotFoundException("Registration has not started yet");
		}

		if (endDate != null && now.isAfter(endDate)) {
			throw new ResourceNotFoundException("Registration is closed");
		}

		List<EventType> eventTypes = event.getEventTypes();

		return eventTypes.stream().map(eventType -> {
			Integer eventTypeQuota = eventType.getQuota();

			List<PricingAvailabilityProjection> availablePricingList = pricingRepository.findAvailablePricingWithQuota(eventType.getId());

			Long registeredCount = orderDetailRepository.countRegisteredByEventTypeId(eventType.getId());

			java.math.BigDecimal currentPrice;
			String pricingId;
			String paymentName;
			Integer totalQuota;
			Integer availableQuota;
			boolean isSpecialPrice;

			if (!availablePricingList.isEmpty()) {
				PricingAvailabilityProjection pricing = availablePricingList.get(0);
				currentPrice = pricing.getPrice();
				pricingId = pricing.getPricingUuid();
				paymentName = pricing.getPaymentName();
				totalQuota = pricing.getQuota();
				availableQuota = pricing.getQuota() - pricing.getUsedQuota().intValue();
				isSpecialPrice = true;
			} else {
				currentPrice = eventType.getPrice();
				pricingId = null;
				paymentName = "Standard";
				Long sumActivePricingQuota = pricingRepository.sumActivePricingQuotaByEventTypeId(eventType.getId());
				Long expiredOrStandardUsed = orderDetailRepository.countByEventTypeIdWithExpiredOrNullPricing(eventType.getId());
				totalQuota = eventTypeQuota != null 
						? eventTypeQuota - sumActivePricingQuota.intValue()
						: null;
				availableQuota = totalQuota != null 
						? totalQuota - expiredOrStandardUsed.intValue() 
						: null;
				isSpecialPrice = false;
			}

			return EventTypeAvailabilityResponse.builder()
					.eventTypeId(eventType.getUuid())
					.pricingId(pricingId)
					.name(eventType.getName())
					.eventTypeQuota(eventTypeQuota)
					.totalQuota(totalQuota)
					.availableQuota(availableQuota != null ? Math.max(availableQuota, 0) : null)
					.registeredCount(registeredCount.intValue())
					// No quota set on the distance means no limit, not "sold out".
					.isAvailable(availableQuota == null || availableQuota > 0)
					.currentPrice(currentPrice)
					.paymentName(paymentName)
					.isSpecialPrice(isSpecialPrice)
					.build();
		}).toList();
	}

}
