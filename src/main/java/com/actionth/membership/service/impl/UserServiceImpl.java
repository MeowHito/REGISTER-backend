package com.actionth.membership.service.impl;

import com.actionth.membership.service.NotificationService;
import com.actionth.membership.exception.ResourceNotFoundException;
import com.actionth.membership.exception.ValidationException;
import com.actionth.membership.utils.TaxInfoUtils;
import com.actionth.membership.model.PagingData;
import com.actionth.membership.model.Role;
import com.actionth.membership.model.User;
import com.actionth.membership.model.dto.MenuViewDto;
import com.actionth.membership.model.dto.PermissionViewDto;
import com.actionth.membership.model.dto.RoleViewDto;
import com.actionth.membership.model.dto.UserDto;
import com.actionth.membership.model.dto.UserViewDto;
import com.actionth.membership.model.request.GeneralRequest;
import com.actionth.membership.model.request.UseRoleDtoRequest;
import com.actionth.membership.model.request.UserAccountDTORequest;
import com.actionth.membership.model.request.UserProfileDTORequest;
import com.actionth.membership.model.request.UserRegisterDTORequest;
import com.actionth.membership.model.request.UserResetPasswordDTORequest;
import com.actionth.membership.repository.RoleRepository;
import com.actionth.membership.repository.UserRepository;
import com.actionth.membership.service.AWSService;
import com.actionth.membership.service.UserService;
import com.actionth.membership.utils.ContextUtils;
import com.google.api.client.util.Strings;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.Expression;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class UserServiceImpl implements UserService {

    @Value("${jwt.secret-key}")
    private String key;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AWSService awsService;
    private final ModelMapper modelMapper;
    private final RoleRepository roleRepository;
    private final ContextUtils contextUtils;
    private final NotificationService notificationService;

    @Override
    public Page<UserViewDto> findAll(GeneralRequest generalRequest) {
        PagingData paging = generalRequest.getPaging();

        Specification<User> searchSpec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (generalRequest.getActive() != null) {
                predicates.add(cb.equal(root.get("active"), generalRequest.getActive()));
            }

            if (paging != null && paging.getSearch() != null) {
                paging.getSearch().stream()
                        .filter(s -> "roleType".equals(s.getSearchField()) && s.getSearchText() != null)
                        .forEach(s -> predicates.add(cb.equal(root.get("role").get("roleType"), s.getSearchText())));

                paging.getSearch().stream()
                        .filter(s -> "name".equals(s.getSearchField()) && s.getSearchText() != null
                                && !s.getSearchText().isBlank())
                        .forEach(s -> predicates.add(nameContains(root, cb, s.getSearchText())));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        boolean admin = isCurrentUserAdmin();
        // Only a request without paging gets every row (the pending-organizer list). Page 0 is the
        // first page: since the old-system import there are ~12k users, and treating page 0 as
        // "everything" made the user list map them all on every visit.
        if (paging == null || paging.getSize() < 1) {
            List<UserViewDto> dtos = userRepository.findAll(
                    searchSpec,
                    Sort.by(Sort.Direction.DESC, "id")).stream()
                    .map(u -> mapViewUserToDto(u, admin))
                    .toList();
            return new PageImpl<>(dtos);
        } else {
            Pageable pageable = PageRequest.of(
                    paging.getPage(),
                    paging.getSize(),
                    paging.getSortField() != null
                            ? Sort.by(Sort.Direction.fromString(paging.getSortDirection()), paging.getSortField())
                            : Sort.by(Sort.Direction.DESC, "id"));

            return userRepository.findAll(searchSpec, pageable)
                    .map(u -> mapViewUserToDto(u, admin));
        }
    }

    /** firstName / lastName (Thai or English) contains the text, or the full "first last" name does. */
    private Predicate nameContains(Root<User> root, CriteriaBuilder cb, String text) {
        String like = "%" + text.trim().toLowerCase() + "%";
        List<Predicate> any = new ArrayList<>();
        for (String[] pair : new String[][] { { "firstName", "lastName" }, { "firstNameEn", "lastNameEn" } }) {
            Expression<String> first = cb.lower(cb.coalesce(root.get(pair[0]), ""));
            Expression<String> last = cb.lower(cb.coalesce(root.get(pair[1]), ""));
            any.add(cb.like(first, like));
            any.add(cb.like(last, like));
            any.add(cb.like(cb.concat(cb.concat(first, " "), last), like));
        }
        return cb.or(any.toArray(new Predicate[0]));
    }

    @Override
    public Map<String, Long> countByRoleType() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Object[] row : userRepository.countGroupByRoleType()) {
            counts.put((String) row[0], (Long) row[1]);
        }
        return counts;
    }

    @Override
    public User findById(Integer id) {
        Optional<User> user = userRepository.findById(id);
        if (user.isPresent()) {
            return user.get();
        } else {
            throw new ResourceNotFoundException("User not found with id: " + id);
        }
    }

    @Override
    public User findByEmail(String email) {
        Optional<User> user = userRepository.findByEmail(email);
        if (user.isPresent()) {
            return user.get();
        } else {
            throw new ResourceNotFoundException("User not found with email: " + email);
        }
    }

    @Override
    public User findByUuid(String uuid) {
        Optional<User> user = userRepository.findByUuid(uuid);
        if (user.isPresent()) {
            return user.get();
        } else {
            throw new ResourceNotFoundException("User not found with uuid: " + uuid);
        }
    }

    @Override
    public User findByIdNo(String idNo) {
        Optional<User> user = userRepository.findByIdNo(idNo);
        if (user.isPresent()) {
            return user.get();
        } else {
            throw new ResourceNotFoundException("User not found with idNo: " + idNo);
        }
    }

    @Override
    public UserDto createUser(UserRegisterDTORequest userDto) {
        if (userRepository.existsByEmail(userDto.getEmail())) {
            throw new ValidationException("อีเมลนี้มีบัญชีอยู่แล้ว กรุณาเข้าสู่ระบบ หรือกด \"ลืมรหัสผ่าน\"");
        }
        User user = modelMapper.map(userDto, User.class);

        if (!Strings.isNullOrEmpty(userDto.getPassword())) {
            user.setPassword(passwordEncoder.encode(userDto.getPassword()));
        }

        Role role = new Role();
        if ("guest".equalsIgnoreCase(userDto.getRole())) {
            role = roleRepository.findByRole("guest")
                    .orElseThrow(() -> new IllegalArgumentException("Role not found: guest"));
        } else if ("organizer".equalsIgnoreCase(userDto.getRole())) {
            role = roleRepository.findByRole("organizer")
                    .orElseThrow(() -> new IllegalArgumentException("Role not found: organizer"));
            // Organizers must be approved (activated) by an admin before they can sign in
            // and access the back office. They start in a pending (inactive) state.
            user.setActive(false);
        } else if ("admin".equalsIgnoreCase(userDto.getRole())) {
            role = roleRepository.findByRole("admin")
                    .orElseThrow(() -> new IllegalArgumentException("Role not found: admin"));
        }

        user.setRole(role);

        // Tax / payout details are organizer-only; validate them, and drop them for anyone else.
        boolean organizer = "organizer".equalsIgnoreCase(userDto.getRole());
        TaxInfoUtils.apply(user, organizer
                ? new TaxInfoUtils.TaxInfo(userDto.getTaxpayerType(), userDto.getTaxId(), userDto.getBranchCode(),
                        userDto.getBankName(), userDto.getBankAccountName(), userDto.getBankAccountNo())
                : new TaxInfoUtils.TaxInfo(null, null, null, null, null, null), false);

        User saved = userRepository.save(user);
        if ("organizer".equalsIgnoreCase(userDto.getRole())) {
            notificationService.organizerPending(saved);
        }
        return mapUserToDto(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserDto updateUser(UserProfileDTORequest userDto) {
        User user = userRepository.findByUuid(userDto.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        User actor = getCurrentUserSession();
        if (actor == null || (!"admin".equalsIgnoreCase(actor.getRole().getRoleType())
                && !user.getUuid().equals(actor.getUuid()))) {
            throw new ValidationException("ท่านไม่มีสิทธิ์ในการแก้ไขข้อมูลผู้ใช้นี้");
        }

        user.setFirstName(userDto.getFirstName());
        user.setLastName(userDto.getLastName());
        user.setFirstNameEn(userDto.getFirstNameEn());
        user.setLastNameEn(userDto.getLastNameEn());
        user.setCompanyName(userDto.getCompanyName());
        user.setGender(userDto.getGender());
        user.setBirthDate(userDto.getBirthDate());
        user.setPhone(userDto.getPhone());
        user.setPhoneCountryCode(userDto.getPhoneCountryCode());
        user.setNationality(userDto.getNationality());
        // Only allow setting idNo if not already set, unless current user is admin
        User currentUser = getCurrentUserSession();
        boolean isAdmin = currentUser != null && "admin".equalsIgnoreCase(currentUser.getRole().getRoleType());
        if (isAdmin || user.getIdNo() == null || user.getIdNo().isBlank()) {
            user.setIdNo(userDto.getIdNo());
        }
        user.setHealthIssues(userDto.getHealthIssues());
        user.setBloodType(userDto.getBloodType());
        user.setEmergencyContact(userDto.getEmergencyContact());
        user.setEmergencyRelation(userDto.getEmergencyRelation());
        user.setEmergencyPhone(userDto.getEmergencyPhone());
        user.setEmergencyPhoneCountryCode(userDto.getEmergencyPhoneCountryCode());
        user.setPrefixPath(userDto.getPrefixPath());
        user.setPictureUrl(userDto.getPictureUrl());
        user.setSignatureUrl(userDto.getSignatureUrl());
        user.setAddress(userDto.getAddress());
        user.setProvince(userDto.getProvince());
        user.setAmphoe(userDto.getAmphoe());
        user.setDistrict(userDto.getDistrict());
        user.setZipcode(userDto.getZipcode());
        user.setShippingAddress(userDto.getShippingAddress());
        user.setShippingProvince(userDto.getShippingProvince());
        user.setShippingAmphoe(userDto.getShippingAmphoe());
        user.setShippingDistrict(userDto.getShippingDistrict());
        user.setShippingZipcode(userDto.getShippingZipcode());
        TaxInfoUtils.apply(user, new TaxInfoUtils.TaxInfo(userDto.getTaxpayerType(), userDto.getTaxId(),
                userDto.getBranchCode(), userDto.getBankName(), userDto.getBankAccountName(),
                userDto.getBankAccountNo()), true);

        if (Boolean.TRUE.equals(userDto.getTranferApprover()) &&
                userDto.getApproverId() != null) {
            // Only the current approver (or an admin) may hand the role over; otherwise any
            // account could make itself or a friend the signer printed on contracts.
            if (!isAdmin && !Boolean.TRUE.equals(user.getIsApprover())) {
                throw new ValidationException("เฉพาะผู้อนุมัติปัจจุบันหรือผู้ดูแลระบบเท่านั้นที่โอนสิทธิ์ผู้อนุมัติได้");
            }
            User tranferUser = userRepository.findByUuid(userDto.getApproverId())
                    .orElseThrow(() -> new ResourceNotFoundException("Tranfer User not found"));
            if (tranferUser.getRole() == null || !"admin".equalsIgnoreCase(tranferUser.getRole().getRoleType())) {
                throw new ValidationException("ผู้ลงนามเอกสารต้องเป็นผู้ดูแลระบบ");
            }
            // Exactly one signer: clear everyone else, then set the target. An admin who is not
            // the signer may hand it to themselves (e.g. when nobody holds it); before, that
            // cleared the flag on the same row right after setting it.
            boolean self = Objects.equals(tranferUser.getId(), user.getId());
            for (User current : userRepository.findAllByIsApprover(true)) {
                if (!Objects.equals(current.getId(), tranferUser.getId()) && !Objects.equals(current.getId(), user.getId())) {
                    current.setIsApprover(false);
                    userRepository.save(current);
                }
            }
            if (self) {
                user.setIsApprover(true);
            } else {
                user.setIsApprover(false);
                tranferUser.setIsApprover(true);
                userRepository.save(tranferUser);
            }
        }

        User saved = userRepository.save(user);
        return mapUserToDto(saved);
    }

    @Override
    public void deleteUser(String uuid, String mode) {
        if ("hard".equals(mode)) {
            User entity = userRepository.findByUuid(uuid)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found"));
            userRepository.delete(entity);
        } else if ("soft".equals(mode)) {
            User entity = userRepository.findByUuid(uuid)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found"));
            entity.setActive(false);
            userRepository.save(entity);
        }
    }

    @Override
    public UserDto getById(Integer id) {
        User user = this.findById(id);
        return mapUserToDto(user);
    }

    @Override
    public UserDto getByEmail(String email) {
        User user = this.findByEmail(email);
        return mapUserToDto(user);
    }

    @Override
    public UserDto getByUuid(String uuid) {
        User currentUser = getCurrentUserSession();
        if (currentUser != null && !"admin".equalsIgnoreCase(currentUser.getRole().getRoleType())
                && !uuid.equals(currentUser.getUuid())) {
            throw new ValidationException("ท่านไม่มีสิทธิ์ในการเข้าถึงข้อมูล");
        }
        User user = this.findByUuid(uuid);
        return mapUserToDto(user);
    }

    @Override
    public UserDto getByIdNo(String idNo) {
        User user = this.findByIdNo(idNo);
        return mapUserToDto(user);
    }

    @Override
    public List<UserViewDto> getUserActiveByRole(String role) {
        List<User> users = userRepository.findAllActiveUsersByRole(role);
        boolean admin = isCurrentUserAdmin();
        return users.stream().map(u -> mapViewUserToDto(u, admin)).toList();
    }

    @Override
    public List<UserViewDto> getUserActiveByRoleType(String roleType) {
        List<User> users = userRepository.findAllActiveUsersByRoleType(roleType);
        boolean admin = isCurrentUserAdmin();
        return users.stream().map(u -> mapViewUserToDto(u, admin)).toList();
    }

    @Override
    public String getToken(UserDto userDto) {
        User user = this.findByUuid(userDto.getId());
        return Jwts.builder()
                .setSubject(user.getId().toString())
                .claim("authorities", "ROLE_" + userDto.getRole().getRoleType().toUpperCase())
                .setIssuedAt(new Date())
                .setExpiration(Date.from(Instant.now().plus(14, ChronoUnit.DAYS)))
                .signWith(Keys.hmacShaKeyFor(key.getBytes()))
                .compact();
    }

    @Override
    public String getApproverSignatureImg() {
        return userRepository.findFirstByIsApprover(true)
                .map(User::getSignatureUrl)
                .orElse(null);
    }

    @Override
    public UserDto updatePassword(UserAccountDTORequest userDto) {
        User user = getCurrentUserSession();

        if (user == null) {
            throw new ValidationException("ไม่พบผู้ใช้งาน");
        }

        if (!passwordEncoder.matches(userDto.getOpw(), user.getPassword())) {
            throw new ValidationException("รหัสผ่านเดิมไม่ถูกต้อง");
        }

        user.setPassword(passwordEncoder.encode(userDto.getNpw()));

        User saved = userRepository.save(user);

        return mapUserToDto(saved);
    }

    @Override
    public UserDto resetPassword(UserResetPasswordDTORequest userDto) {
        User currentUser = getCurrentUserSession();
        if (currentUser == null || !"admin".equalsIgnoreCase(currentUser.getRole().getRoleType())) {
            throw new ValidationException("ขออภัย ท่านไม่มีสิทธิในการรีเซตรหัสผ่าน");
        }

        User user = this.findByUuid(userDto.getId());

        user.setPassword(passwordEncoder.encode(userDto.getNpw()));

        User saved = userRepository.save(user);

        return mapUserToDto(saved);
    }

    @Override
    public void updateStatus(UserProfileDTORequest userDto) {
        User user = this.findByUuid(userDto.getId());

        // Activating an organizer is the approval step: only admins holding the approver
        // flag may do it (deactivating, and every other role, stays open to any admin).
        boolean organizer = user.getRole() != null && "organizer".equalsIgnoreCase(user.getRole().getRoleType());
        if (organizer && Boolean.TRUE.equals(userDto.getActive()) && !Boolean.TRUE.equals(user.getActive())) {
            User actor = getCurrentUserSession();
            if (actor == null || !Boolean.TRUE.equals(actor.getCanApproveOrganizer())) {
                throw new ValidationException("ท่านไม่มีสิทธิ์อนุมัติผู้จัดงาน กรุณาติดต่อแอดมินที่มีสิทธิ์อนุมัติ");
            }
        }

        user.setActive(userDto.getActive());
        userRepository.save(user);
    }

    @Override
    public void updateApprover(String uuid, boolean canApprove) {
        User user = this.findByUuid(uuid);
        if (user.getRole() == null || !"admin".equalsIgnoreCase(user.getRole().getRoleType())) {
            throw new ValidationException("กำหนดสิทธิ์อนุมัติผู้จัดงานได้เฉพาะผู้ใช้ที่เป็นแอดมิน");
        }
        user.setCanApproveOrganizer(canApprove);
        userRepository.save(user);
    }

    @Override
    public void updateRole(UseRoleDtoRequest userDto) {
        User user = this.findByUuid(userDto.getUserId());
        Role role = roleRepository.findByUuid(userDto.getRoleId())
                .orElseThrow(() -> new IllegalArgumentException("Role not found: " + userDto.getRoleId()));
        user.setRole(role);
        userRepository.save(user);
    }

    private UserDto mapUserToDto(User user) {
        UserDto userMapper = modelMapper.map(user, UserDto.class);
        userMapper.setId(user.getUuid());

        if (user.getRole() != null) {
            RoleViewDto roleDto = modelMapper.map(user.getRole(), RoleViewDto.class);

            List<PermissionViewDto> permissionDtos = user.getRole().getPermissions().stream()
                    .filter(p -> Boolean.TRUE.equals(p.getCanRead()))
                    .map(permission -> {
                        PermissionViewDto dto = modelMapper.map(permission, PermissionViewDto.class);

                        if (permission.getMenu() != null) {
                            MenuViewDto menuDto = modelMapper.map(permission.getMenu(), MenuViewDto.class);
                            dto.setMenu(menuDto);
                        }

                        return dto;
                    })
                    .toList();

            roleDto.setPermissions(permissionDtos);
            userMapper.setRole(roleDto);
        }

        String prefixPath = user.getPrefixPath();
        if (prefixPath != null && !prefixPath.isEmpty()) {
            try {
                if (user.getPictureUrl() != null) {
                    String publicUrl = awsService.getPublicUrl(prefixPath, user.getPictureUrl());
                    userMapper.setThumbPictureUrl(publicUrl);
                }
                if (user.getSignatureUrl() != null) {
                    String signaturePublicUrl = awsService.getPublicUrl(prefixPath, user.getSignatureUrl());
                    userMapper.setThumbSignatureUrl(signaturePublicUrl);
                }
            } catch (SQLException e) {
                log.error("Unable to generate public URL: {}", e.getMessage());
            }
        }

        return userMapper;
    }

    private boolean isCurrentUserAdmin() {
        User currentUser = getCurrentUserSession();
        return currentUser != null && "admin".equalsIgnoreCase(currentUser.getRole().getRoleType());
    }

    private UserViewDto mapViewUserToDto(User user) {
        return mapViewUserToDto(user, isCurrentUserAdmin());
    }

    private UserViewDto mapViewUserToDto(User user, boolean admin) {
        UserViewDto userMapper = modelMapper.map(user, UserViewDto.class);
        userMapper.setId(user.getUuid());
        userMapper.setRole(null);
        userMapper.setRoleType(null);
        userMapper.setActive(null);
        userMapper.setIsApprover(null);
        userMapper.setHasSignature(null);

        if (admin) {
                userMapper.setRole(user.getRole().getRole());
                userMapper.setRoleType(user.getRole().getRoleType());
                userMapper.setActive(user.getActive());
                userMapper.setCanApproveOrganizer(Boolean.TRUE.equals(user.getCanApproveOrganizer()));
                userMapper.setIsApprover(Boolean.TRUE.equals(user.getIsApprover()));
                userMapper.setHasSignature(user.getSignatureUrl() != null && !user.getSignatureUrl().isBlank());
                String prefixPath = user.getPrefixPath();
                String thumbPictureUrl = user.getPictureUrl();
                if (prefixPath != null && !prefixPath.isEmpty()) {
                    try {
                        String publicUrl = awsService.getPublicUrl(prefixPath, thumbPictureUrl);
                        userMapper.setThumbPictureUrl(publicUrl);
                    } catch (SQLException e) {
                        log.error("Unable to generate public URL: {}", e.getMessage());
                    }
                }
            }
        
        return userMapper;
    }

    @Override
    public User getCurrentUserSession() {
        Integer currentUser = contextUtils.getCurrentUserIdOrNull();
        if (currentUser == null) {
            return null;
        }
        return this.findById(contextUtils.getCurrentUserIdOrNull());
    }
}
