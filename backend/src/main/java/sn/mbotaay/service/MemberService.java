package sn.mbotaay.service;

import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Member;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.ConflictException;
import sn.mbotaay.service.Exceptions.NotFoundException;
import sn.mbotaay.web.Dtos.CreateMemberRequest;
import sn.mbotaay.web.Dtos.ImportResult;
import sn.mbotaay.web.Dtos.ImportRow;
import sn.mbotaay.web.Dtos.ImportRowError;
import sn.mbotaay.web.Dtos.MemberStats;

/**
 * Gestion des membres. Aucune suppression physique : un membre qui part est suspendu, démissionnaire,
 * exclu ou archivé, et son historique financier reste intact.
 */
@Service
public class MemberService {

    private static final Set<String> SORTABLE = Set.of("lastName", "firstName", "memberNumber", "joinedOn", "status");
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("d/M/uuuu"), DateTimeFormatter.ofPattern("d-M-uuuu"));
    private static final Set<MemberStatus> NEEDS_REASON = Set.of(
            MemberStatus.SUSPENDED, MemberStatus.RESIGNED, MemberStatus.EXCLUDED);
    private static final Set<MemberStatus> LEAVING = Set.of(
            MemberStatus.RESIGNED, MemberStatus.EXCLUDED, MemberStatus.ARCHIVED);
    private static final List<InstallmentStatus> OPEN = List.of(InstallmentStatus.PENDING, InstallmentStatus.PARTIAL);

    private final MemberRepository members;
    private final InstallmentRepository installments;
    private final AuditService audit;
    private final SubscriptionLimitService subscriptionLimits;

    public MemberService(MemberRepository members, InstallmentRepository installments, AuditService audit,
                         SubscriptionLimitService subscriptionLimits) {
        this.members = members;
        this.installments = installments;
        this.audit = audit;
        this.subscriptionLimits = subscriptionLimits;
    }

    // ------------------------------------------------------------------ lecture

    /** Par défaut (status = null), les membres archivés sont masqués. */
    @Transactional(readOnly = true)
    public Page<Member> search(MemberStatus status, String category, String sex, String q,
                               int page, int size, String sortField, String direction) {
        Specification<Member> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            } else {
                p.add(cb.notEqual(root.get("status"), MemberStatus.ARCHIVED));
            }
            if (category != null && !category.isBlank()) {
                p.add(cb.equal(cb.lower(root.get("category")), category.trim().toLowerCase(Locale.ROOT)));
            }
            if (sex != null && !sex.isBlank()) {
                p.add(cb.equal(root.get("sex"), sex));
            }
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.or(
                        cb.like(cb.lower(root.get("firstName")), like, '\\'),
                        cb.like(cb.lower(root.get("lastName")), like, '\\'),
                        cb.like(root.get("phone"), like, '\\'),
                        cb.like(cb.lower(root.get("memberNumber")), like, '\\')));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        String field = SORTABLE.contains(sortField) ? sortField : "lastName";
        Sort sort = "desc".equalsIgnoreCase(direction) ? Sort.by(field).descending() : Sort.by(field).ascending();
        if (!field.equals("lastName")) {
            sort = sort.and(Sort.by("lastName", "firstName"));
        }
        int safeSize = Math.min(Math.max(size, 1), 100);
        return members.findAll(spec, PageRequest.of(Math.max(page, 0), safeSize, sort));
    }

    @Transactional(readOnly = true)
    public Member get(UUID id) {
        return members.findById(id).orElseThrow(() -> new NotFoundException("Membre introuvable"));
    }

    @Transactional(readOnly = true)
    public List<String> categories() {
        return members.categories();
    }

    @Transactional(readOnly = true)
    public MemberStats stats() {
        Map<String, Long> by = new LinkedHashMap<>();
        for (MemberStatus s : MemberStatus.values()) {
            by.put(s.name(), 0L);
        }
        long total = 0;
        for (Object[] row : members.countGroupedByStatus()) {
            long n = ((Number) row[1]).longValue();
            by.put(((MemberStatus) row[0]).name(), n);
            total += n;
        }
        return new MemberStats(by, total);
    }

    // ------------------------------------------------------------------ écriture

    @Transactional
    public Member create(CreateMemberRequest r, AuthPrincipal actor) {
        String phone = requirePhone(r.phone());
        assertPhoneFree(phone, null);
        subscriptionLimits.assertCanCreateMembers(actor.organizationId(), 1);
        Member m = new Member();
        m.setMemberNumber(format(members.maxMemberNumber() + 1));
        apply(m, r, phone);
        // Un numéro de membre en double (créations simultanées) est rejeté par la contrainte unique => 409.
        members.saveAndFlush(m);
        audit.log(actor, "MEMBER_CREATED", "member", m.getId(), Map.of("memberNumber", m.getMemberNumber()));
        return m;
    }

    @Transactional
    public Member update(UUID id, CreateMemberRequest r, AuthPrincipal actor) {
        Member m = get(id);
        if (m.getStatus() == MemberStatus.ARCHIVED) {
            throw new BusinessRuleException("Un membre archivé n'est pas modifiable : restaurez-le d'abord.");
        }
        String phone = requirePhone(r.phone());
        assertPhoneFree(phone, id);
        apply(m, r, phone);
        members.saveAndFlush(m);
        audit.log(actor, "MEMBER_UPDATED", "member", m.getId(), Map.of("memberNumber", m.getMemberNumber()));
        return m;
    }

    /**
     * Suspension, démission, exclusion, archivage ou retour à l'état actif.
     * Un membre qui a des échéances impayées ne peut ni démissionner, ni être exclu, ni être archivé :
     * on ne perd jamais la trace d'une dette.
     */
    @Transactional
    public Member changeStatus(UUID id, MemberStatus target, String reason, AuthPrincipal actor) {
        Member m = get(id);
        MemberStatus from = m.getStatus();
        if (from == target) {
            throw new BusinessRuleException("Le membre a déjà ce statut.");
        }
        if (from == MemberStatus.ARCHIVED && target != MemberStatus.ACTIVE) {
            throw new BusinessRuleException("Un membre archivé ne peut être que restauré (statut actif).");
        }
        if (NEEDS_REASON.contains(target) && (reason == null || reason.isBlank())) {
            throw new BusinessRuleException("Un motif est obligatoire pour ce changement de statut.");
        }
        if (LEAVING.contains(target) && installments.existsByMemberIdAndStatusIn(id, OPEN)) {
            throw new BusinessRuleException(
                    "Ce membre a des échéances impayées : soldez-les ou annulez-les avant ce changement.");
        }
        m.setStatus(target);
        members.saveAndFlush(m);
        Map<String, Object> details = new HashMap<>();
        details.put("from", from.name());
        details.put("to", target.name());
        if (reason != null && !reason.isBlank()) {
            details.put("reason", reason.trim());
        }
        audit.log(actor, "MEMBER_STATUS_CHANGED", "member", m.getId(), details);
        return m;
    }

    /**
     * Import en lot (lignes lues dans un CSV/Excel côté navigateur).
     * dryRun = true : valide et renvoie le rapport sans rien enregistrer.
     * Les lignes valides sont importées, les autres sont listées avec leur numéro de ligne et la raison.
     */
    @Transactional
    public ImportResult importRows(List<ImportRow> rows, boolean dryRun, AuthPrincipal actor) {
        record Parsed(int line, ImportRow row, String phone, String sex, LocalDate joinedOn) {}

        List<ImportRowError> errors = new ArrayList<>();
        List<Parsed> candidates = new ArrayList<>();
        Set<String> phoneVariants = new HashSet<>();

        for (int i = 0; i < rows.size(); i++) {
            ImportRow r = rows.get(i);
            int line = r.line() != null ? r.line() : i + 2;
            String err = null;
            String phone = null;
            String sex = null;
            LocalDate date = null;
            if (blank(r.firstName()) || blank(r.lastName())) {
                err = "Nom et prénom obligatoires.";
            } else if (r.firstName().trim().length() > 100 || r.lastName().trim().length() > 100) {
                err = "Nom ou prénom trop long (100 caractères maximum).";
            } else if ((phone = PhoneNormalizer.normalize(r.phone())) == null) {
                err = "Numéro de téléphone invalide : « " + nullToEmpty(r.phone()) + " ».";
            } else if (!blank(r.sex()) && (sex = parseSex(r.sex())) == null) {
                err = "Sexe invalide (attendu : F ou M).";
            } else if (!blank(r.joinedOn()) && (date = parseDate(r.joinedOn())) == null) {
                err = "Date d'adhésion invalide (format AAAA-MM-JJ ou JJ/MM/AAAA).";
            } else if (length(r.address()) > 200 || length(r.profession()) > 100
                    || length(r.category()) > 100 || length(r.notes()) > 1000) {
                err = "Un champ dépasse la longueur autorisée.";
            }
            if (err != null) {
                errors.add(new ImportRowError(line, err));
            } else {
                candidates.add(new Parsed(line, r, phone, sex, date));
                phoneVariants.addAll(PhoneNormalizer.variants(phone));
            }
        }

        // Doublons : déjà présents en base, ou répétés dans le fichier
        Set<String> existingKeys = new HashSet<>();
        for (Member m : members.findByPhoneIn(phoneVariants)) {
            String n = PhoneNormalizer.normalize(m.getPhone());
            if (n != null) {
                existingKeys.add(PhoneNormalizer.key(n));
            }
        }
        Set<String> seenInFile = new HashSet<>();
        List<Parsed> valid = new ArrayList<>();
        for (Parsed c : candidates) {
            String key = PhoneNormalizer.key(c.phone());
            if (existingKeys.contains(key)) {
                errors.add(new ImportRowError(c.line(), "Ce numéro est déjà utilisé par un membre existant."));
            } else if (!seenInFile.add(key)) {
                errors.add(new ImportRowError(c.line(), "Numéro en double dans le fichier."));
            } else {
                valid.add(c);
            }
        }
        errors.sort((a, b) -> Integer.compare(a.line(), b.line()));

        int created = 0;
        if (!dryRun && !valid.isEmpty()) {
            subscriptionLimits.assertCanCreateMembers(actor.organizationId(), valid.size());
            int next = members.maxMemberNumber();
            List<Member> toSave = new ArrayList<>();
            for (Parsed c : valid) {
                Member m = new Member();
                m.setMemberNumber(format(++next));
                m.setFirstName(c.row().firstName().trim());
                m.setLastName(c.row().lastName().trim());
                m.setPhone(c.phone());
                m.setSex(c.sex());
                m.setAddress(emptyToNull(c.row().address()));
                m.setProfession(emptyToNull(c.row().profession()));
                m.setCategory(emptyToNull(c.row().category()));
                m.setNotes(emptyToNull(c.row().notes()));
                if (c.joinedOn() != null) {
                    m.setJoinedOn(c.joinedOn());
                }
                toSave.add(m);
            }
            members.saveAll(toSave);
            members.flush();
            created = toSave.size();
            audit.log(actor, "MEMBERS_IMPORTED", "member", null,
                    Map.of("created", created, "rejected", errors.size(), "total", rows.size()));
        }
        return new ImportResult(dryRun, rows.size(), valid.size(), created, errors);
    }

    // ------------------------------------------------------------------ internes

    private void apply(Member m, CreateMemberRequest r, String phone) {
        m.setFirstName(r.firstName().trim());
        m.setLastName(r.lastName().trim());
        m.setPhone(phone);
        m.setSex(emptyToNull(r.sex()));
        m.setAddress(emptyToNull(r.address()));
        m.setProfession(emptyToNull(r.profession()));
        m.setCategory(emptyToNull(r.category()));
        m.setNotes(emptyToNull(r.notes()));
        if (r.joinedOn() != null) {
            m.setJoinedOn(r.joinedOn());
        }
    }

    private static String requirePhone(String raw) {
        String phone = PhoneNormalizer.normalize(raw);
        if (phone == null) {
            throw new BusinessRuleException("Numéro de téléphone invalide.");
        }
        return phone;
    }

    private void assertPhoneFree(String phone, UUID excludeId) {
        for (Member other : members.findByPhoneIn(PhoneNormalizer.variants(phone))) {
            if (!other.getId().equals(excludeId)) {
                throw new ConflictException("Ce numéro est déjà utilisé par " + other.getFirstName() + " "
                        + other.getLastName() + " (" + other.getMemberNumber() + ").");
            }
        }
    }

    private static String format(int n) {
        return String.format(Locale.ROOT, "M%04d", n);
    }

    private static String parseSex(String raw) {
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "f", "femme", "féminin", "feminin", "female" -> "F";
            case "m", "homme", "masculin", "male" -> "M";
            default -> null;
        };
    }

    private static LocalDate parseDate(String raw) {
        String s = raw.trim();
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException ignored) {
            // essayer les formats français
        }
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                return LocalDate.parse(s, f);
            } catch (DateTimeParseException ignored) {
                // format suivant
            }
        }
        return null;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static int length(String s) {
        return s == null ? 0 : s.trim().length();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
