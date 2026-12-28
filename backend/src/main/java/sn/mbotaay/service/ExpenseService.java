package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.ExpenseStatus;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.domain.Expense;
import sn.mbotaay.domain.LedgerEntry;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.ExpenseRepository;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;
import sn.mbotaay.tenant.TenantContext;

@Service
public class ExpenseService {
    public record ExpenseView(UUID id, FundScope fundScope, sn.mbotaay.domain.Enums.LedgerAccount accountType, UUID tontineId, String tontineName,
                              String category, String description, long amountXof, ExpenseStatus status,
                              UUID createdBy, String createdByName, UUID validatedBy, String validatedByName,
                              Instant createdAt, Instant validatedAt) {}

    private final ExpenseRepository expenses;
    private final TontineRepository tontines;
    private final LedgerRepository ledger;
    private final UserRepository users;
    private final AuditService audit;
    private final EntityManager em;

    public ExpenseService(ExpenseRepository expenses, TontineRepository tontines, LedgerRepository ledger,
                          UserRepository users, AuditService audit, EntityManager em) {
        this.expenses = expenses; this.tontines = tontines; this.ledger = ledger; this.users = users; this.audit = audit; this.em = em;
    }

    @Transactional(readOnly = true)
    public List<ExpenseView> list() { return views(expenses.findTop500ByOrderByCreatedAtDesc()); }

    @Transactional
    public ExpenseView create(FundScope scope, LedgerAccount accountType, UUID tontineId, String category, String description, long amount, AuthPrincipal actor) {
        if (amount <= 0) throw new BusinessRuleException("Le montant doit être positif.");
        if (category == null || category.trim().length() < 2 || category.trim().length() > 80)
            throw new BusinessRuleException("La catégorie doit contenir de 2 à 80 caractères.");
        if (description == null || description.trim().length() < 2 || description.trim().length() > 500)
            throw new BusinessRuleException("Le motif doit contenir de 2 à 500 caractères.");
        Tontine t = null;
        if (scope == FundScope.TONTINE) {
            if (tontineId == null) throw new BusinessRuleException("Choisissez la tontine dont la caisse sera débitée.");
            t = tontines.findById(tontineId).orElseThrow(() -> new NotFoundException("Tontine introuvable"));
            if (t.getStatus() == sn.mbotaay.domain.Enums.TontineStatus.CLOSED)
                throw new BusinessRuleException("Une tontine clôturée ne peut pas recevoir de nouvelle dépense.");
        } else if (tontineId != null) throw new BusinessRuleException("Une dépense générale ne doit pas désigner de tontine.");
        Expense e = new Expense();
        e.setFundScope(scope); e.setAccountType(accountType); e.setTontineId(tontineId); e.setCategory(category.trim()); e.setDescription(description.trim());
        e.setAmountXof(amount); e.setCreatedBy(actor.userId()); e.setStatus(ExpenseStatus.PENDING_VALIDATION);
        expenses.saveAndFlush(e);
        Map<String,Object> d = details(e); d.put("tontineName", t == null ? null : t.getName());
        audit.log(actor, "EXPENSE_RECORDED", "expense", e.getId(), d);
        String creatorName = users.findById(actor.userId()).map(AppUser::getFullName).orElse("?");
        return view(e, t == null ? null : t.getName(), creatorName, null);
    }

    @Transactional
    public ExpenseView validate(UUID id, AuthPrincipal actor) {
        Expense e = lock(id);
        requireStatus(e, ExpenseStatus.PENDING_VALIDATION, "Seule une dépense en attente peut être validée.");
        if (e.getCreatedBy().equals(actor.userId())) throw new BusinessRuleException("La validation doit être faite par une autre personne que l'auteur.");
        lockFund(e);
        long incoming = e.getFundScope() == FundScope.TONTINE
                ? ledger.sumByTontineAndAccount(e.getTontineId(),e.getAccountType(),Direction.IN) : ledger.sumByScopeAndAccount(FundScope.ORGANIZATION,e.getAccountType(),Direction.IN);
        long outgoing = e.getFundScope() == FundScope.TONTINE
                ? ledger.sumByTontineAndAccount(e.getTontineId(),e.getAccountType(),Direction.OUT) : ledger.sumByScopeAndAccount(FundScope.ORGANIZATION,e.getAccountType(),Direction.OUT);
        long balance = incoming - outgoing;
        if (balance < e.getAmountXof()) throw new BusinessRuleException("Fonds insuffisants (" + balance + " FCFA disponibles).");
        e.setStatus(ExpenseStatus.VALIDATED); e.setValidatedBy(actor.userId()); e.setValidatedAt(Instant.now());
        ledger.save(LedgerEntry.forExpense(e.getFundScope(),e.getAccountType(), e.getTontineId(), EntryType.EXPENSE, Direction.OUT, e.getAmountXof(),
                e.getId(), null, reference(e), e.getCategory() + " — " + e.getDescription(), actor.userId()));
        audit.log(actor, "EXPENSE_VALIDATED", "expense", e.getId(), details(e));
        return view(e);
    }

    @Transactional
    public ExpenseView reject(UUID id, String reason, AuthPrincipal actor) {
        Expense e = lock(id);
        requireStatus(e, ExpenseStatus.PENDING_VALIDATION, "Seule une dépense en attente peut être refusée.");
        if (e.getCreatedBy().equals(actor.userId())) throw new BusinessRuleException("Le refus doit être décidé par une autre personne que l'auteur.");
        String note = requireReason(reason);
        e.setStatus(ExpenseStatus.CANCELLED);
        Map<String,Object> d = details(e); d.put("reason", note);
        audit.log(actor, "EXPENSE_REJECTED", "expense", e.getId(), d);
        return view(e);
    }

    @Transactional
    public ExpenseView reverse(UUID id, String reason, AuthPrincipal actor) {
        Expense e = lock(id);
        requireStatus(e, ExpenseStatus.VALIDATED, "Seule une dépense validée peut être contrepassée.");
        String note = requireReason(reason);
        LedgerEntry original = ledger.findFirstByExpenseIdAndEntryType(id, EntryType.EXPENSE)
                .orElseThrow(() -> new IllegalStateException("Écriture comptable introuvable pour la dépense " + id));
        ledger.save(LedgerEntry.forExpense(e.getFundScope(),e.getAccountType(), e.getTontineId(), EntryType.REVERSAL, Direction.IN, e.getAmountXof(),
                e.getId(), original.getId(), reference(e) + "-REV", "Contrepassation : " + note, actor.userId()));
        e.setStatus(ExpenseStatus.REVERSED);
        Map<String,Object> d = details(e); d.put("reason", note); d.put("reversedEntryId", original.getId().toString());
        audit.log(actor, "EXPENSE_REVERSED", "expense", id, d);
        return view(e);
    }

    private void lockFund(Expense e) {
        if (e.getFundScope() == FundScope.TONTINE) {
            Tontine t=tontines.findByIdForUpdate(e.getTontineId()).orElseThrow(() -> new NotFoundException("Tontine introuvable"));
            if(t.getStatus()==sn.mbotaay.domain.Enums.TontineStatus.CLOSED)throw new BusinessRuleException("Une tontine clôturée ne peut plus débiter sa caisse.");
        } else {
            UUID org = TenantContext.requireTenantId();
            em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:k, 0))")
                    .setParameter("k", "org-fund|" + org).getSingleResult();
        }
    }
    private Expense lock(UUID id) { return expenses.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Dépense introuvable")); }
    private static void requireStatus(Expense e, ExpenseStatus wanted, String message) { if (e.getStatus() != wanted) throw new BusinessRuleException(message); }
    private static String requireReason(String s) { if (s == null || s.trim().length() < 5 || s.trim().length() > 500) throw new BusinessRuleException("Un motif de 5 à 500 caractères est obligatoire."); return s.trim(); }
    private static String reference(Expense e) { return "DEP-" + e.getId().toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT); }
    private static Map<String,Object> details(Expense e) { Map<String,Object> d=new HashMap<>(); d.put("scope",e.getFundScope().name()); d.put("accountType",e.getAccountType().name()); d.put("tontineId",e.getTontineId()==null?null:e.getTontineId().toString()); d.put("category",e.getCategory()); d.put("amountXof",e.getAmountXof()); d.put("status",e.getStatus().name()); return d; }
    private ExpenseView view(Expense e) { String name=e.getTontineId()==null?null:tontines.findById(e.getTontineId()).map(Tontine::getName).orElse("?"); Map<UUID,String> names=userNames(List.of(e)); return view(e,name,names.get(e.getCreatedBy()),names.get(e.getValidatedBy())); }
    private ExpenseView view(Expense e,String tn,String creator,String validator) { return new ExpenseView(e.getId(),e.getFundScope(),e.getAccountType(),e.getTontineId(),tn,e.getCategory(),e.getDescription(),e.getAmountXof(),e.getStatus(),e.getCreatedBy(),creator,e.getValidatedBy(),validator,e.getCreatedAt(),e.getValidatedAt()); }
    private List<ExpenseView> views(List<Expense> list) {
        if (list.isEmpty()) return List.of();
        Map<UUID,String> tn=tontines.findAllById(list.stream().map(Expense::getTontineId).filter(java.util.Objects::nonNull).distinct().toList()).stream().collect(Collectors.toMap(Tontine::getId,Tontine::getName));
        Map<UUID,String> un=userNames(list);
        return list.stream().map(e->view(e,tn.get(e.getTontineId()),un.get(e.getCreatedBy()),un.get(e.getValidatedBy()))).toList();
    }
    private Map<UUID,String> userNames(List<Expense> list) { return users.findAllById(list.stream().flatMap(e->java.util.stream.Stream.of(e.getCreatedBy(),e.getValidatedBy())).filter(java.util.Objects::nonNull).distinct().toList()).stream().collect(Collectors.toMap(AppUser::getId,AppUser::getFullName)); }
}
